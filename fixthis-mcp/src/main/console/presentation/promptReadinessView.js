// @requires state.js, annotations.js, viewmodel/reliabilityPresentation.js, viewmodel/annotationPresentation.js
            function promptReadinessState() {
              if (pollingUseCases.getState().promptActionInFlight) {
                return {
                  state: 'busy',
                  label: 'Preparing handoff...',
                  title: 'Preparing the local handoff. Buttons are disabled until this finishes.',
                };
              }
              const annotations = toolbarAnnotations();
              if (!state.session || annotations.length === 0) {
                return {
                  state: 'empty',
                  label: 'No annotations ready',
                  title: 'Add an annotation to prepare an agent handoff.',
                };
              }
              const unsent = annotations.filter(item => item.delivery !== 'sent');
              const ready = currentPromptAnnotations();
              const missing = unsent.length - ready.length;
              const warningCount = ready.reduce((total, item) => total + reliabilityWarnings(item).length, 0);
              if (ready.length > 0) {
                const itemKind = draftFlow() ? 'draft' : 'saved';
                return {
                  state: missing > 0 ? 'blocked' : (warningCount > 0 ? 'warn' : 'ready'),
                  label: handoffScope(ready, missing).summary,
                  title: 'Ready to hand off ' + countLabel(ready.length, itemKind + ' annotation', itemKind + ' annotations') +
                    (missing > 0 ? '. ' + countLabel(missing, 'annotation needs', 'annotations need') + ' a comment.' : '') +
                    (missing === 0 && warningCount > 0 ? ' Reliability warnings will be included in the handoff.' : '.'),
                };
              }
              if (missing > 0) {
                return {
                  state: 'blocked',
                  label: countLabel(missing, 'missing comment', 'missing comments'),
                  title: 'Add a comment before copying or saving feedback.',
                };
              }
              if (annotations.some(item => lifecyclePhase(item) === 'sent_modified')) {
                return {
                  state: 'modified',
                  label: 'Re-save needed',
                  title: 'Edits changed after handoff. Re-save before agent work.',
                };
              }
              if (annotations.some(item => item.delivery === 'sent')) {
                return {
                  state: 'sent',
                  label: 'Saved to MCP',
                  title: 'Saved to MCP. Agent can read this local queue.',
                };
              }
              return {
                state: 'empty',
                label: 'No annotations ready',
                title: 'Annotate a UI target and add a comment to enable handoff.',
              };
            }

            function renderPromptReadiness() {
              if (!promptReadiness) return;
              const readiness = promptReadinessState();
              promptReadiness.dataset.state = readiness.state;
              const label = readiness.label;
              const review = document.getElementById('handoffReview');
              if (review?.open) document.getElementById('reviewScope').textContent = handoffReviewText();
              if (promptReadiness.textContent !== label) promptReadiness.textContent = label;
              promptReadiness.title = readiness.title;
              copyPromptButton.title = readiness.title;
              sendAgentButton.title = readiness.title;
            }

function handoffScope(items, missing) {
  const draft = draftFlow();
  const screens = state.session?.screens || [];
  const ids = new Set(items.map(item => draft ? draft.screen?.screenId : item.screenId));
  const frames = [...ids].map(id => draft ? draft.screen : screens.find(screen => screen.screenId === id));
  const policy = runtimeEvidenceController().effectivePolicy();
  const skip = policy === 'auto_on_handoff' && ids.size > 1;
  const mode = skip ? 'Auto skipped' : policy === 'auto_on_handoff' ? 'Auto' : policy === 'off' ? 'Off' : 'Manual';
  const summary = [
    countLabel(items.length, 'note', 'notes'),
    ids.has(undefined) ? 'Screens unknown' : countLabel(ids.size, 'screen', 'screens'),
    countLabel(missing, 'pin excluded', 'pins excluded'),
    'Save · ' + mode,
  ].join(' · ');
  return { draft, frames, summary, skip, mode };
}

function handoffReviewText() {
  const ready = currentPromptAnnotations();
  const missing = pinOnlyDraftItems(toolbarAnnotations().filter(item => item.delivery !== 'sent')).length;
  const { draft, frames, summary, skip, mode } = handoffScope(ready, missing);
  const lines = [summary, 'Copy Prompt runs no automatic diagnostics.'];
  if (!ready.length) lines.push('Add a note to a pin before copying or saving.');
  else if (skip) lines.push('Auto diagnostics skipped because the notes span multiple screens.');
  else if (mode === 'Auto') lines.push('Save to MCP collects baseline diagnostics for this screen.');
  else lines.push('Save to MCP runs no automatic diagnostics.');
  if (missing) lines.push('Copy keeps empty pins. A successful save removes them.');
  if (draft) {
    lines.push('', 'Unsaved notes. Target confidence and screenshot references are unknown before saving.');
  } else if (ready.length) {
    const images = frames.filter(screen => screen?.screenshot?.desktopFullPath || screen?.screenshot?.fullPath);
    const crops = ready.filter(item => item.screenshotCrop?.desktopCropPath);
    lines.push('', frames.every(Boolean) ? countLabel(images.length + crops.length, 'screenshot reference', 'screenshot references') : 'Screenshot references unknown');
    for (const item of ready) lines.push('Note ' + (item.sequenceNumber ?? '—') + ' · Target confidence ' + reliabilityConfidence(item));
  }
  if (state.session) lines.push('', 'Session ' + state.session.sessionId);
  if (draft) lines.push('Preview ' + draft.previewId);
  const visible = draft?.screen || latestScreen();
  if (visible?.screenId && !frames.some(screen => screen?.screenId === visible.screenId)) {
    lines.push('Displayed screen · ' + visible.screenId);
  }
  for (const screen of frames) lines.push(screenCaption(screen) + ' · ' + (screen?.screenId || 'ID unknown'));
  return lines.join('\n');
}
