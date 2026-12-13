export function areaOf(todo) {
  return todo.area === 'life' ? 'life' : 'work';
}

export function entriesIn(state, area) {
  const ids = new Set(state.todos.filter(t => areaOf(t) === area).map(t => t.id));
  return state.scheduleEntries.filter(entry => ids.has(entry.todoId));
}

export function bindAreas(onChange) {
  const buttons = document.querySelectorAll('[data-area]');
  const select = area => {
    for (const button of buttons) button.setAttribute('aria-pressed', String(button.dataset.area === area));
    onChange(area);
  };
  for (const button of buttons) button.onclick = () => select(button.dataset.area);
  return select;
}
