import type { Action, HistoryEntry } from './api';
import { plural, text } from './text';

const TIME = new Intl.DateTimeFormat(text.locale, { dateStyle: 'short', timeStyle: 'short' });

export interface HistoryActions {
  act(action: Action, entry: HistoryEntry): void;
  view(entry: HistoryEntry): void;
}

/** Lista das construções do mundo. Só é refeita quando muda, para não tirar o foco do teclado. */
export class HistoryList {
  private shown = '';

  constructor(private readonly list: HTMLElement, private readonly actions: HistoryActions) {}

  show(entries: HistoryEntry[], hasPending: boolean, dimension: string): void {
    const key = JSON.stringify([entries, hasPending, dimension]);
    if (key === this.shown) return;
    this.shown = key;
    this.list.replaceChildren(...entries.map((entry) => this.row(entry, hasPending, dimension)));
    if (entries.length === 0) {
      const empty = document.createElement('li');
      empty.textContent = text.historyEmpty;
      this.list.append(empty);
    }
  }

  private row(entry: HistoryEntry, hasPending: boolean, dimension: string): HTMLElement {
    const row = document.createElement('li');
    const title = document.createElement('strong');
    title.textContent = entry.title;
    const details = document.createElement('p');
    details.textContent = [
      text[entry.state], TIME.format(entry.time), plural(entry.blocks, text.blocks),
    ].join(' · ');
    const buttons = document.createElement('div');
    buttons.className = 'actions';
    const add = (label: string, run: () => void, disabled = false) => {
      const button = document.createElement('button');
      button.type = 'button';
      button.textContent = label;
      button.setAttribute('aria-label', `${label}: ${entry.title}`);
      button.disabled = disabled;
      if (disabled) button.title = text.decideFirst;
      button.addEventListener('click', run);
      buttons.append(button);
    };
    if (entry.intact) {
      if (entry.state === 'applied') {
        add(text.undo, () => this.actions.act('undo', entry));
        add(text.adjust, () => this.actions.act('adjust', entry), hasPending);
      } else {
        add(text.bringBack, () => this.actions.act('adjust', entry), hasPending);
      }
    } else {
      details.textContent += ` · ${text.missingMod}`;
    }
    if (entry.state === 'applied' && entry.dimension === dimension) add(text.see, () => this.actions.view(entry));
    row.append(title, details, buttons);
    return row;
  }
}
