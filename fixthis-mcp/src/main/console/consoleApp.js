// @requires connectionBrowserAdapter.js, previewBrowserAdapter.js, pollingBrowserAdapter.js, toolModeUseCases.js, statusSurfaceRegistry.js
            // consoleApp.js — top-level FSM boot factory.
            // Aggregates the connection, preview, polling, tool-mode, and draft
            // FSMs into one structured handle. Cross-FSM coordination
            // wires happen here at boot time (not in a global event bus).
            //
            // Renderers read the connection through state.connection, so its FSM
            // state is projected there. The others are read through getState().
            function createConsoleApp({ state } = {}) {
              const connection = createBrowserConnectionUseCases((next) => {
                if (state) state.connection = { ...next };
              });
              const preview = createBrowserPreviewUseCases();
              const polling = createBrowserPollingUseCases();
              const toolMode = createToolModeUseCases();
              const statusSurfaceRegistry = createStatusSurfaceRegistry();
              if (typeof window !== 'undefined') window.__statusSurfaceRegistry = statusSurfaceRegistry;
              return { connection, preview, polling, statusSurfaceRegistry, toolMode };
            }
