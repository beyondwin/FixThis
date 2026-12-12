// @requires state.js, studioWorkflowAdapter.js, draftWorkspace.js, draftUseCases.js, annotations.js, preview.js, runtimeEvidence.js
            function promptUnavailableMessage() {
              if (!state.session) return 'Select a history item before copying or sending annotations.';
              const annotations = toolbarAnnotations();
              if (!annotations.length) return 'The selected history item has no annotations to send.';
              if (!annotations.some(hasWrittenAnnotationComment)) return 'Add a comment to at least one annotation before copying or sending it.';
              return 'No completed annotations are ready to send.';
            }

            function ensurePromptAnnotationsAvailable() {
              const annotations = currentPromptAnnotations();
              if (annotations.length) return annotations;
              const message = promptUnavailableMessage();
              error.textContent = message;
              throw new Error(message);
            }

            function saveResidualPinOnlyDraft(source, items, options) {
              if (!source?.workspaceId || !items.length) return;
              const ports = createBrowserDraftPorts();
              const workspace = {
                ...createFrozenDraftWorkspace({
                  workspaceId: ports.ids.nextWorkspaceId(),
                  context: source.context,
                  screen: source.screen,
                  screenshotUrl: source.screenshotUrl,
                }),
                focusedItemId: items[0].draftItemId,
                items,
              };
              ports.storage.saveWorkspace(draftWorkspaceRecoveryEnvelope(workspace));
              if (options.keepActive) {
                replaceDraftWorkspace(workspace);
                persistCurrentPendingState();
              }
              return workspace;
            }

            async function persistAndCollectItemIds(options = {}) {
                const before = (state.session && Array.isArray(state.session.items)) ? state.session.items : [];
                const beforeIds = new Set(before.map(item => item.itemId));
                if (draftFlow()) {
                    flushFocusedPendingComment();
                    const writtenDraftItems = commentedDraftItems(draftItemList());
                    if (writtenDraftItems.length === 0) {
                        throw new Error('Add a comment to at least one annotation before sending.');
                    }
                    const persisted = await persistPendingFeedbackItems({
                        onlyWrittenComments: true,
                        keepResidualDraftActive: options.keepResidualDraftActive !== false,
                        onResidual: options.onResidual,
                    });
                    if (!persisted) return null;
                }
                const after = (state.session && Array.isArray(state.session.items)) ? state.session.items : [];
                const newlyPersisted = after.filter(item => !beforeIds.has(item.itemId)).map(item => item.itemId);
                if (newlyPersisted.length === 0) {
                    // No new items: fall back to currently-pending (already-sent or already-drafted) prompt selection.
                    const fallback = currentPromptAnnotations().map(item => item.itemId).filter(Boolean);
                    if (fallback.length === 0) throw new Error('Add a comment to at least one annotation before sending.');
                    return fallback;
                }
                return newlyPersisted;
            }

            async function fetchHandoffPreview(sessionId, itemIds) {
                const headers = new Headers({ 'Content-Type': 'application/json' });
                const token = window.FixThisConsoleConfig?.consoleToken;
                if (token) headers.set('X-FixThis-Console-Token', token);
                const response = await fetch(`/api/sessions/${encodeURIComponent(sessionId)}/handoff-preview`, {
                    method: 'POST',
                    headers,
                    body: JSON.stringify({ itemIds }),
                });
                if (!response.ok) {
                    throw await readStructuredError(response);
                }
                return response.text();
            }

            async function markItemsHandedOff(sessionId, itemIds) {
                return await requestJson(
                    '/api/sessions/' + encodeURIComponent(sessionId) + '/items/mark-handed-off',
                    {
                        method: 'POST',
                        headers: { 'Content-Type': 'application/json' },
                        body: JSON.stringify({ itemIds }),
                    }
                );
            }

            async function restoreLivePreviewAfterPromptPersistence() {
                if (draftFlow()) return;
                if (!state.session) return;
                startLivePreviewPolling();
                if (userConnectionState(state.connection?.current) !== 'ready') return;
                try {
                    await refreshPreview();
                } catch (cause) {
                    console.warn('[fixthis] prompt preview refresh failed:', cause);
                }
            }

            async function copyPrompt() {
                store.dispatch({ type: 'COPY_PROMPT_CLICKED' });
                if (pollingUseCases.getState().promptActionInFlight) return;
                const decision = decideCurrentStudioWorkflow(StudioWorkflowAction.COPY_PROMPT_CLICKED);
                if (surfaceStudioWorkflowDecision(decision)) return;
                await withMutationLock(async () => {
                    clearSuccessStatus();
                    ensurePromptAnnotationsAvailable();
                    pollingUseCases.setPromptActionInFlight(true);
                    updateComposerState();
                    const labelSpan = copyPromptButton.querySelector('span:not(.button-icon)');
                    const originalLabel = labelSpan ? labelSpan.textContent : null;
                    let copied = false;
                    try {
                        const sessionId = draftWorkspace?.context?.sessionId || state.session?.sessionId;
                        if (!sessionId) throw new Error('Feedback session context is missing. Re-capture and try again.');
                        const context = { sessionId, generation: pollingUseCases.getState().mutationGeneration };
                        const itemIds = await persistAndCollectItemIds();
                        if (!itemIds || !handoffContextMatches(context)) return;
                        const markdown = await fetchHandoffPreview(sessionId, itemIds);
                        if (!handoffContextMatches(context)) return;
                        // Spec S1.4.2: clipboard failure routes through
                        // NotificationCenter (warning banner) instead of the
                        // legacy showError path, then short-circuits so we do
                        // not mark items handed off or flip `copied`.
                        try {
                            await copyTextToClipboard(markdown);
                        } catch {
                            const dialog = document.getElementById('manualCopy');
                            if (dialog && state.session?.sessionId === sessionId) {
                                const body = dialog.querySelector('textarea');
                                body.value = markdown;
                                dialog.showModal();
                                body.select();
                            }
                            notificationCenter.notify({
                                severity: 'warning',
                                surface: 'banner',
                                dedupeKey: 'clipboard_fallback',
                                title: 'Copy failed',
                                detail: 'Select the prompt and copy it manually.',
                            });
                            return;
                        }
                        copied = true;
                        try {
                            const updated = await markItemsHandedOff(sessionId, itemIds);
                            if (state.session?.sessionId !== sessionId) return;
                            setConsoleSession(updated);
                            await refreshSessionsWhenEventsDisconnected();
                            renderInspectorRegion();
                        } catch (markError) {
                            showWarning('Copied, but MCP handoff status was not updated. Copy again after the connection recovers to update item state.');
                        }
                    } finally {
                        pollingUseCases.setPromptActionInFlight(false);
                        if (copied) await restoreLivePreviewAfterPromptPersistence();
                        updateComposerState();
                        if (copied && labelSpan) {
                            labelSpan.textContent = 'Copied ✓';
                            setTimeout(() => {
                                if (labelSpan.textContent === 'Copied ✓') labelSpan.textContent = originalLabel;
                            }, 1500);
                        }
                    }
                });
            }

            function runtimeEvidenceHandoffSuccessMessage(runtimeEvidence) {
                if (!runtimeEvidence) return 'Saved to MCP ✓ — agent will pick up';
                if (runtimeEvidence.attempted === false) {
                    if (runtimeEvidence.skippedReason === 'off') return 'Saved to MCP ✓ — diagnostics Off';
                    if (runtimeEvidence.skippedReason === 'manual') return 'Saved to MCP ✓ — diagnostics Manual';
                    return 'Saved to MCP ✓ — diagnostics skipped';
                }
                if (runtimeEvidence.status === 'complete') return 'Saved to MCP ✓ — diagnostics complete';
                if (runtimeEvidence.status === 'partial') return 'Saved to MCP ✓ — diagnostics partial';
                if (runtimeEvidence.status === 'failed') return 'Saved to MCP ✓ — diagnostics failed';
                if (runtimeEvidence.status === 'unsupported') return 'Saved to MCP ✓ — diagnostics unsupported';
                return 'Saved to MCP ✓ — diagnostics finished';
            }

            function handoffContextMatches(context, sessionId = state.session?.sessionId, generation = pollingUseCases.getState().mutationGeneration) {
                return Boolean(context && context.sessionId === sessionId && context.generation === generation);
            }

            async function sendAgentPrompt() {
                store.dispatch({ type: 'SAVE_TO_MCP_CLICKED' });
                if (pollingUseCases.getState().promptActionInFlight) return;
                const decision = decideCurrentStudioWorkflow(StudioWorkflowAction.SAVE_TO_MCP_CLICKED);
                if (surfaceStudioWorkflowDecision(decision)) return;
                await withMutationLock(async () => {
                    clearSuccessStatus();
                    ensurePromptAnnotationsAvailable();
                    pollingUseCases.setPromptActionInFlight(true);
                    updateComposerState();
                    let sent = false;
                    let successMessage = 'Saved to MCP ✓ — agent will pick up';
                    try {
                        const sessionId = draftWorkspace?.context?.sessionId || state.session?.sessionId;
                        if (!sessionId) throw new Error('Feedback session context is missing. Re-capture and try again.');
                        const handoffContext = {
                            sessionId,
                            generation: pollingUseCases.getState().mutationGeneration,
                        };
                        await runtimeEvidenceController().awaitPolicySettled(sessionId);
                        if (!handoffContextMatches(handoffContext)) return;
                        let residual;
                        const itemIds = await persistAndCollectItemIds({
                            keepResidualDraftActive: false,
                            onResidual: workspace => { residual = workspace; },
                        });
                        if (!itemIds || !handoffContextMatches(handoffContext)) return;
                        showStatus('Collecting diagnostics…', { variant: 'info' });
                        const result = await requestJson('/api/agent-handoffs', {
                            method: 'POST',
                            headers: { 'Content-Type': 'application/json' },
                            body: JSON.stringify({
                                sessionId,
                                itemIds
                            }),
                        });
                        if (!handoffContextMatches(handoffContext)) {
                            await refreshSessionsWhenEventsDisconnected();
                            return;
                        }
                        if (residual) createBrowserDraftPorts().storage.deleteWorkspace(sessionId, residual.workspaceId);
                        setConsoleSession(result.session);
                        comment.value = '';
                        resetComposer();
                        clearPreview();
                        await refreshSessionsWhenEventsDisconnected();
                        render();
                        successMessage = runtimeEvidenceHandoffSuccessMessage(result.runtimeEvidence);
                        sent = true;
                    } finally {
                        pollingUseCases.setPromptActionInFlight(false);
                        if (sent) await restoreLivePreviewAfterPromptPersistence();
                        updateComposerState();
                        if (sent) showSuccess(successMessage, 3000);
                    }
                });
            }
