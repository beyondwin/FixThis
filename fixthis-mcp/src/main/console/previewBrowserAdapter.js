// @requires previewFsm.js, previewUseCases.js, preview.js
// previewBrowserAdapter.js — wires previewUseCases into the browser
// environment. Lives separately so state.js stays free of FSM details
// and the use cases get an explicit entry point for tests.
//
// The api.capture port resolves to the requestLivePreview
// function declared in preview.js — these symbols share lexical scope
// inside the bundled IIFE, so the adapter sees them at call time.

function createBrowserPreviewUseCases() {
  return createPreviewUseCases({
    initialState: createInitialPreviewState(),
    api: {
      capture: () => requestLivePreview(),
    },
    storage: typeof localStorage !== 'undefined' ? localStorage : { setItem: () => {} },
  });
}
