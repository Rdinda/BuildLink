import type { Action, HistoryEntry } from './api';

const STATES: Record<HistoryEntry['state'], string> = {
  applied: 'Construída',
  undone: 'Desfeita',
  rejected: 'Recusada',
  superseded: 'Trocada por outra',
};
const TIME = new Intl.DateTimeFormat('pt-BR', { dateStyle: 'short', timeStyle: 'short' });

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
      empty.textContent = 'As construções que você aprovar, recusar ou desfizer aparecem aqui.';
      this.list.append(empty);
    }
  }

  private row(entry: HistoryEntry, hasPending: boolean, dimension: string): HTMLElement {
    const row = document.createElement('li');
    const title = document.createElement('strong');
    title.textContent = entry.title;
    const details = document.createElement('p');
    details.textContent = [
      STATES[entry.state], TIME.format(entry.time), `${entry.blocks.toLocaleString('pt-BR')} blocos`,
    ].join(' · ');
    const buttons = document.createElement('div');
    buttons.className = 'actions';
    const add = (label: string, run: () => void, disabled = false) => {
      const button = document.createElement('button');
      button.type = 'button';
      button.textContent = label;
      button.setAttribute('aria-label', `${label}: ${entry.title}`);
      button.disabled = disabled;
      if (disabled) button.title = 'Aprove ou recuse a prévia atual primeiro';
      button.addEventListener('click', run);
      buttons.append(button);
    };
    if (entry.intact) {
      if (entry.state === 'applied') {
        add('Desfazer', () => this.actions.act('undo', entry));
        add('Ajustar', () => this.actions.act('adjust', entry), hasPending);
      } else {
        add('Trazer de volta', () => this.actions.act('adjust', entry), hasPending);
      }
    } else {
      details.textContent += ' · falta o mod de alguns blocos';
    }
    if (entry.state === 'applied' && entry.dimension === dimension) add('Ver', () => this.actions.view(entry));
    row.append(title, details, buttons);
    return row;
  }
}
