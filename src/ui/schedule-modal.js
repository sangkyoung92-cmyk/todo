import {
  configureDateTextInput,
  readDateInputValue,
  setDateInputValue,
} from '../utils/date-input.js';

const areaInput = document.getElementById('task-area');
const overlay = document.getElementById('schedule-modal-overlay');
const modal = document.getElementById('schedule-modal');
const cancelBtn = document.getElementById('schedule-modal-cancel');
const submitBtn = document.getElementById('schedule-modal-submit');
const projectInput = document.getElementById('schedule-modal-project');
const textInput = document.getElementById('schedule-modal-text');
const deadlineInput = document.getElementById('schedule-modal-deadline');
const descriptionInput = document.getElementById('schedule-modal-description');
const titleEl = modal.querySelector('.todo-modal-header h3');
const diffBtns = modal.querySelectorAll('.todo-modal-diff-btn');

let resolveFn = null;
let selectedDiff = '\uC911';

function setDiff(diff) {
  selectedDiff = diff;
  diffBtns.forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.diff === diff);
  });
}

function openModal(defaults = {}) {
  const hasPrefilledText = typeof defaults.text === 'string' && defaults.text.trim().length > 0;
  const modalTitle = defaults.title || (hasPrefilledText ? '할 일 \uC218\uC815' : '할 일 \uCD94\uAC00');
  const submitLabel = defaults.submitLabel || (hasPrefilledText ? '\uC800\uC7A5' : '\uCD94\uAC00');

  areaInput.value = document.querySelector('[data-area][aria-pressed="true"]')?.dataset.area || 'work';
  projectInput.value = defaults.projectName || '';
  textInput.value = defaults.text || '';
  descriptionInput.value = defaults.description || '';
  setDateInputValue(deadlineInput, defaults.deadline || '');
  titleEl.textContent = modalTitle;
  submitBtn.textContent = submitLabel;
  modal.setAttribute('aria-label', modalTitle);
  setDiff(defaults.difficulty || '\uC911');
  overlay.classList.add('open');
  modal.classList.add('open');
  setTimeout(() => textInput.focus(), 50);
}

function closeModal(result = null) {
  overlay.classList.remove('open');
  modal.classList.remove('open');
  if (resolveFn) {
    resolveFn(result);
    resolveFn = null;
  }
}

function submit() {
  const text = textInput.value.trim();
  const deadline = readDateInputValue(deadlineInput, { allowEmpty: true, report: true });

  if (!text) {
    textInput.focus();
    return;
  }

  if (deadline === undefined) {
    deadlineInput.focus();
    return;
  }

  closeModal({
    projectName: projectInput.value.trim(),
    text,
    area: areaInput.value,
    deadline,
    difficulty: selectedDiff,
    description: descriptionInput.value.trim(),
  });
}

diffBtns.forEach((btn) => {
  btn.addEventListener('click', () => setDiff(btn.dataset.diff));
});

configureDateTextInput(deadlineInput);

cancelBtn.addEventListener('click', () => closeModal(null));
overlay.addEventListener('click', () => closeModal(null));
submitBtn.addEventListener('click', submit);

textInput.addEventListener('keydown', (event) => {
  if (event.key === 'Enter') {
    event.preventDefault();
    submit();
  }
  if (event.key === 'Escape') {
    event.preventDefault();
    closeModal(null);
  }
});

descriptionInput.addEventListener('keydown', (event) => {
  if (event.key === 'Escape') {
    event.preventDefault();
    closeModal(null);
  }
});

document.addEventListener('keydown', (event) => {
  if (event.key === 'Escape' && modal.classList.contains('open')) {
    closeModal(null);
  }
});

export function showScheduleModal(defaults = {}) {
  return new Promise((resolve) => {
    resolveFn = resolve;
    openModal(defaults);
  });
}
