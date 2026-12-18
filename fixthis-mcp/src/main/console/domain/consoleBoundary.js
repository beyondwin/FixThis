// @requires (none)
function okBoundary(value) {
  return Object.freeze({ ok: true, value });
}

function errorBoundary(code, message) {
  return Object.freeze({ ok: false, error: Object.freeze({ code, message }) });
}

function normalizeStoredJson(text) {
  if (!text) return okBoundary(null);
  try {
    return okBoundary(JSON.parse(text));
  } catch (_) {
    return errorBoundary('invalid_storage_payload', 'Storage payload is not valid JSON.');
  }
}
