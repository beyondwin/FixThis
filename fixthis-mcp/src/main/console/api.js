// @requires state.js
            class ConsoleRequestError extends Error {
              constructor({ status, error, message, action, details, bodyText }) {
                super(message || error || bodyText || ('HTTP ' + status));
                this.name = 'ConsoleRequestError';
                this.status = status;
                this.error = error || null;
                this.action = action || null;
                this.details = details || {};
                this.bodyText = bodyText || '';
              }
            }

            function responseContentType(response) {
              if (!response?.headers) return '';
              if (typeof response.headers.get === 'function') return response.headers.get('content-type') || '';
              if (typeof response.headers.get === 'undefined' && typeof response.headers[Symbol.iterator] === 'function') {
                for (const [key, value] of response.headers) {
                  if (String(key).toLowerCase() === 'content-type') return String(value);
                }
              }
              return '';
            }

            async function readStructuredError(response) {
              const bodyText = await response.text();
              const contentType = responseContentType(response);
              if (contentType.includes('application/json') || bodyText.trim().startsWith('{')) {
                try {
                  const parsed = JSON.parse(bodyText);
                  return new ConsoleRequestError({
                    status: response.status,
                    error: parsed.error,
                    message: parsed.message,
                    action: parsed.action,
                    details: parsed.details,
                    bodyText,
                  });
                } catch (_) {
                  return new ConsoleRequestError({ status: response.status, bodyText });
                }
              }
              return new ConsoleRequestError({ status: response.status, bodyText });
            }

            function consoleRequestHeaders(initialHeaders = {}) {
              const headers = new Headers(initialHeaders);
              const token = window.FixThisConsoleConfig?.consoleToken;
              if (token) headers.set('X-FixThis-Console-Token', token);
              return headers;
            }

            function consoleCapabilityUrl(path) {
              const token = window.FixThisConsoleConfig?.consoleToken;
              if (!token || /[?&]consoleToken=/.test(path)) return path;
              const separator = path.includes('?') ? '&' : '?';
              return path + separator + 'consoleToken=' + encodeURIComponent(token);
            }

            async function requestJson(path, options = {}) {
              const headers = consoleRequestHeaders(options.headers || {});
              const response = await fetch(path, { ...options, headers });
              if (!response.ok) {
                const err = await readStructuredError(response);
                // Spec S1.4.1: fire the reload_console banner before propagating.
                if (typeof surfaceReloadConsoleNotice === 'function') surfaceReloadConsoleNotice(err);
                throw err;
              }
              return readSessionBody(response);
            }

            async function readSessionBody(response) {
              const body = await response.json();
              const etag = response.headers?.get?.('X-FixThis-Draft-Revision');
              if (body?.sessionId && etag) {
                // Only the session object decoded from this exact HTTP response owns the base.
                Object.defineProperty(body, 'draftBase', { value: {
                  etag, instance: response.headers.get('X-FixThis-Draft-Instance'),
                } });
              }
              return body;
            }

            async function copyTextToClipboard(text) {
              try {
                if (navigator.clipboard?.writeText) {
                  await navigator.clipboard.writeText(text);
                  return;
                }
              } catch (cause) {
                // Fall back below for browser surfaces that deny Clipboard API writes.
              }
              const fallback = document.createElement('textarea');
              fallback.value = text;
              fallback.setAttribute('readonly', '');
              fallback.style.position = 'fixed';
              fallback.style.top = '-9999px';
              fallback.style.left = '-9999px';
              document.body.appendChild(fallback);
              fallback.focus();
              fallback.select();
              let copied;
              try { copied = document.execCommand('copy'); }
              finally { fallback.remove(); }
              if (!copied) throw new Error('Copy failed. Select the prompt and copy it manually.');
            }

            function friendlyErrorMessage(message) {
              const raw = String(message || '');
              const lower = raw.toLowerCase();
              if (
                raw.includes('Bridge closed before sending a response') ||
                (lower.includes('bridge') && lower.includes('timed out')) ||
                raw.includes('Could not connect to FixThis bridge')
              ) {
                return 'Connection paused. Your work is saved.';
              }
              if (raw.includes('DEVICE_NOT_AVAILABLE')) return 'Check your phone, then try again.';
              return raw;
            }

            function showError(cause) {
              if (cause?.status === 403 && cause?.action === 'reload_console') {
                surfaceReloadConsoleNotice(new ConsoleRequestError(cause));
                return;
              }
              showStatus(
                friendlyErrorMessage(cause && cause.message ? cause.message : cause),
                { variant: 'error', assertive: true },
              );
            }
