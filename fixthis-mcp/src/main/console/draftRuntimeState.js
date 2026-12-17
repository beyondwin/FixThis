// @requires draftWorkspace.js
// draftRuntimeState.js - owns the draft workspace. The flow, items, focus, and
// selection on screen are read from it and written to it, so an edit cannot
// leave them pointing at another item.

function createDraftRuntimeState({ persistCurrentDraftWorkspaceIfNeeded } = {}) {
  let draftWorkspace = createEmptyDraftWorkspace();
  let draftCommandQueue = null;

  function currentDraftWorkspace() {
    return draftWorkspace;
  }

  function draftFlow() {
    if (draftWorkspace.lifecycle === DraftLifecycle.EMPTY) return null;
    return {
      context: draftWorkspace.context,
      previewId: draftWorkspace.context?.previewId || null,
      screen: draftWorkspace.screen,
      screenshotUrl: draftWorkspace.screenshotUrl,
      frozenAtEpochMillis: draftWorkspace.context?.frozenAtEpochMillis || null,
      activity: draftWorkspace.context?.activityName || null,
      activityDriftWarning: draftWorkspace.activityDriftWarning || null,
    };
  }

  function draftItemList() {
    return draftWorkspaceItems(draftWorkspace);
  }

  function draftFocusIndex() {
    const index = draftItemList().findIndex((item) => item.draftItemId === draftWorkspace.focusedItemId);
    return index < 0 ? null : index;
  }

  function setDraftFocusIndex(index) {
    draftWorkspace = { ...draftWorkspace, focusedItemId: draftItemList()[index]?.draftItemId || null };
  }

  function draftSelection() {
    return draftWorkspace.currentSelection || null;
  }

  function setDraftSelection(selection) {
    draftWorkspace = { ...draftWorkspace, currentSelection: selection || null };
  }

  function currentDraftCommandQueue() {
    return draftCommandQueue;
  }

  function replaceDraftCommandQueue(nextQueue) {
    draftCommandQueue = nextQueue || null;
  }

  // The user may move to another annotation while a save is in flight.
  function withCurrentDraftFocus(workspace) {
    if (workspace?.workspaceId !== draftWorkspace.workspaceId) return workspace;
    const { focusedItemId, currentSelection } = draftWorkspace;
    return { ...workspace, focusedItemId, currentSelection };
  }

  function replaceDraftWorkspace(nextWorkspace) {
    draftWorkspace = nextWorkspace || createEmptyDraftWorkspace();
    if (typeof persistCurrentDraftWorkspaceIfNeeded === 'function') {
      persistCurrentDraftWorkspaceIfNeeded();
    }
  }

  return {
    currentDraftWorkspace,
    draftFlow,
    draftItemList,
    draftFocusIndex,
    setDraftFocusIndex,
    draftSelection,
    setDraftSelection,
    currentDraftCommandQueue,
    replaceDraftCommandQueue,
    withCurrentDraftFocus,
    replaceDraftWorkspace,
  };
}
