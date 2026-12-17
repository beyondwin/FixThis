// @requires draftWorkspace.js
// draftRuntimeState.js - owns the draft workspace and the focus and selection
// shown for it. The flow and item list are read from the workspace.

function createDraftRuntimeState({ persistCurrentDraftWorkspaceIfNeeded } = {}) {
  let draftFlowState = null;
  let draftPinsState = [];
  let draftFocusIndexState = null;
  let draftSelectionState = null;
  let draftWorkspace = createEmptyDraftWorkspace();
  let draftCommandQueue = null;

  function currentDraftWorkspace() {
    return draftWorkspace;
  }

  function draftFlow() {
    return draftFlowState;
  }

  function draftItemList() {
    return draftPinsState;
  }

  function draftFocusIndex() {
    return draftFocusIndexState;
  }

  function setDraftFocusIndex(index) {
    draftFocusIndexState = index;
  }

  function draftSelection() {
    return draftSelectionState;
  }

  function setDraftSelection(selection) {
    draftSelectionState = selection;
  }

  function currentDraftCommandQueue() {
    return draftCommandQueue;
  }

  function replaceDraftCommandQueue(nextQueue) {
    draftCommandQueue = nextQueue || null;
  }

  function replaceDraftWorkspace(nextWorkspace) {
    draftWorkspace = nextWorkspace || createEmptyDraftWorkspace();
    syncDraftWorkspaceCompatibility();
    if (typeof persistCurrentDraftWorkspaceIfNeeded === 'function') {
      persistCurrentDraftWorkspaceIfNeeded();
    }
  }

  function syncDraftWorkspaceCompatibility() {
    if (draftWorkspace.lifecycle === DraftLifecycle.EMPTY) {
      draftFlowState = null;
      draftPinsState = [];
      draftFocusIndexState = null;
      draftSelectionState = null;
      return;
    }
    draftFlowState = {
      context: draftWorkspace.context,
      previewId: draftWorkspace.context?.previewId || null,
      screen: draftWorkspace.screen,
      screenshotUrl: draftWorkspace.screenshotUrl,
      frozenAtEpochMillis: draftWorkspace.context?.frozenAtEpochMillis || null,
      activity: draftWorkspace.context?.activityName || null,
      activityDriftWarning: draftWorkspace.activityDriftWarning || null,
    };
    draftPinsState = draftWorkspace.items || [];
    draftFocusIndexState = draftWorkspace.focusedItemId
      ? draftPinsState.findIndex((item) => item.draftItemId === draftWorkspace.focusedItemId)
      : null;
    if (draftFocusIndexState < 0) draftFocusIndexState = null;
    draftSelectionState = draftWorkspace.currentSelection;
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
    replaceDraftWorkspace,
    syncDraftWorkspaceCompatibility,
  };
}
