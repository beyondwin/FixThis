// @requires (none)
function editingItem(container, id, owner) {
  const input = document.activeElement;
  return !!id && container.contains(input) && input?.dataset.editorId === id && input.dataset.owner === owner;
}

function identifyInputs(inputs, id, owner) {
  for (const input of inputs) {
    input.dataset.editorId = id;
    input.dataset.owner = owner;
  }
}

// A focused IME editor stays mounted. After focus moves to the toolbar,
// a refresh may rebuild the inspector. Restore the range without refocusing.
function rememberEditorSelection(container) {
  const fields = Array.from(container.querySelectorAll('[data-editor-id]'), input => ({
    id: input.id,
    item: input.dataset.editorId,
    owner: input.dataset.owner,
    value: input.value,
    start: input.selectionStart,
    end: input.selectionEnd,
    direction: input.selectionDirection,
    scrollTop: input.scrollTop,
    scrollLeft: input.scrollLeft,
  }));
  return () => {
    for (const field of fields) {
      const input = container.querySelector('#' + field.id);
      if (!input || input.dataset.editorId !== field.item || input.dataset.owner !== field.owner ||
          input.value !== field.value || input.disabled) continue;
      input.setSelectionRange(field.start, field.end, field.direction);
      input.scrollTop = field.scrollTop;
      input.scrollLeft = field.scrollLeft;
    }
  };
}
