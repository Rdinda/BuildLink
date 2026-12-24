const en = {
  locale: 'en',
  view: '3D view of the open world',
  area: 'Area',
  center: 'Center on player',
  import: 'Import build',
  importHint: 'Accepts .schem, .schematic, .litematic and .nbt. You can also drop the file on the page.',
  connecting: 'Connecting to the game…',
  history: 'History',
  historyList: 'Build history',
  adjustments: 'Adjustments',
  turn: 'Rotate',
  turnLeft: 'Rotate left',
  turnRight: 'Rotate right',
  sizeX: 'East-west:',
  sizeY: 'Height:',
  sizeZ: 'North-south:',
  shrinkX: 'Shrink east-west',
  growX: 'Grow east-west',
  shrinkY: 'Shrink the height',
  growY: 'Grow the height',
  shrinkZ: 'Shrink north-south',
  growZ: 'Grow north-south',
  move: 'Move',
  north: 'North',
  south: 'South',
  east: 'East',
  west: 'West',
  up: 'Up',
  down: 'Down',
  arrowsHint: 'Or click the arrows around the preview. Hold Shift to move 5 blocks.',
  approve: 'Approve',
  reject: 'Reject',
  closeUp: 'Close-up',

  placed: ['new block', 'new blocks'],
  replaced: ['replaced', 'replaced'],
  removed: ['removed', 'removed'],
  containers: (count: string) => `Affects ${count}, such as chests.`,
  containerBlocks: ['block with contents', 'blocks with contents'],
  previewTruncated: 'This build has too much detail, so the preview shows only part of it.',
  ignored: (count: string, names: string) => `${count} left out, with no equivalent in this game: ${names}`,
  blocks: ['block', 'blocks'],

  reading: (file: string) => `Reading ${file}…`,
  fileTooLarge: (megabytes: number) => `The file is over ${megabytes} MB`,
  noAnswer: 'The game did not respond. Check in the game before trying again.',
  waitingPlayer: 'Waiting for the player to join the world…',
  position: (x: number, y: number, z: number) => `You are at ${x}, ${y}, ${z}`,
  areaTruncated: 'This area has too much detail, so only part of it is shown. Choose a smaller area.',
  areaUnloaded: 'Part of the area is too far away and the game has not loaded it.',
  openFromGame: 'Open this page from the game: type /buildlink in the chat and click Open 3D viewer.',
  failed: (reason: string) => `The game could not respond: ${reason}. The details are in the game log; the page will keep trying.`,
  offline: 'Not connected to the game. Open a world; the page will reconnect on its own.',
  response: (status: number) => `Response ${status}`,

  applied: 'Built',
  undone: 'Undone',
  rejected: 'Rejected',
  superseded: 'Replaced by another',
  historyEmpty: 'Builds you approve, reject or undo show up here.',
  decideFirst: 'Approve or reject the current preview first',
  undo: 'Undo',
  adjust: 'Adjust',
  bringBack: 'Bring back',
  see: 'View',
  missingMod: 'the mod for some blocks is missing',
};

const pt: typeof en = {
  locale: 'pt-BR',
  view: 'Visualização 3D do mundo aberto',
  area: 'Área',
  center: 'Centralizar no jogador',
  import: 'Importar construção',
  importHint: 'Aceita .schem, .schematic, .litematic e .nbt. Você também pode soltar o arquivo na página.',
  connecting: 'Conectando ao jogo…',
  history: 'Histórico',
  historyList: 'Histórico de construções',
  adjustments: 'Ajustes',
  turn: 'Girar',
  turnLeft: 'Girar para a esquerda',
  turnRight: 'Girar para a direita',
  sizeX: 'Leste-oeste:',
  sizeY: 'Altura:',
  sizeZ: 'Norte-sul:',
  shrinkX: 'Diminuir no sentido leste-oeste',
  growX: 'Aumentar no sentido leste-oeste',
  shrinkY: 'Diminuir a altura',
  growY: 'Aumentar a altura',
  shrinkZ: 'Diminuir no sentido norte-sul',
  growZ: 'Aumentar no sentido norte-sul',
  move: 'Mover',
  north: 'Norte',
  south: 'Sul',
  east: 'Leste',
  west: 'Oeste',
  up: 'Subir',
  down: 'Descer',
  arrowsHint: 'Ou clique nas setas em volta da prévia. Com Shift, move 5 blocos.',
  approve: 'Aprovar',
  reject: 'Recusar',
  closeUp: 'Ver de perto',

  placed: ['bloco novo', 'blocos novos'],
  replaced: ['trocado', 'trocados'],
  removed: ['removido', 'removidos'],
  containers: (count) => `Afeta ${count}, como baús.`,
  containerBlocks: ['bloco com conteúdo', 'blocos com conteúdo'],
  previewTruncated: 'A construção tem detalhes demais e só uma parte aparece na prévia.',
  ignored: (count, names) => `${count} de fora, sem equivalente neste jogo: ${names}`,
  blocks: ['bloco', 'blocos'],

  reading: (file) => `Lendo ${file}…`,
  fileTooLarge: (megabytes) => `O arquivo passa de ${megabytes} MB`,
  noAnswer: 'O jogo não respondeu. Confira no jogo antes de tentar de novo.',
  waitingPlayer: 'Esperando o jogador entrar no mundo…',
  position: (x, y, z) => `Você está em ${x}, ${y}, ${z}`,
  areaTruncated: 'A área tem detalhes demais e só uma parte aparece. Escolha uma área menor.',
  areaUnloaded: 'Parte da área está longe demais e não foi carregada pelo jogo.',
  openFromGame: 'Abra esta página pelo jogo: digite /buildlink no chat e clique em Abrir visualizador 3D.',
  failed: (reason) => `O jogo não conseguiu responder: ${reason}. Os detalhes estão no log do jogo; a página tenta de novo sozinha.`,
  offline: 'Sem conexão com o jogo. Abra um mundo; a página volta sozinha.',
  response: (status) => `Resposta ${status}`,

  applied: 'Construída',
  undone: 'Desfeita',
  rejected: 'Recusada',
  superseded: 'Trocada por outra',
  historyEmpty: 'As construções que você aprovar, recusar ou desfizer aparecem aqui.',
  decideFirst: 'Aprove ou recuse a prévia atual primeiro',
  undo: 'Desfazer',
  adjust: 'Ajustar',
  bringBack: 'Trazer de volta',
  see: 'Ver',
  missingMod: 'falta o mod de alguns blocos',
};

const LANGUAGE_KEY = 'buildlink-language';
const pick = (language: string) => (/^pt/i.test(language) ? pt : en);

/** No idioma do jogo, lembrado da última visita. Antes da primeira, no do navegador. */
export const text = pick(localStorage.getItem(LANGUAGE_KEY) ?? navigator.language);

/** Recarrega a página quando o idioma do jogo é outro. A chave de acesso continua na aba. */
export function followGame(language: string): void {
  localStorage.setItem(LANGUAGE_KEY, language);
  if (pick(language) !== text) location.reload();
}

export const number = (value: number) => value.toLocaleString(text.locale);

export const plural = (count: number, [one, many]: string[]) => `${number(count)} ${count === 1 ? one : many}`;

/** Preenche o que está em `data-text`, `data-label` e `data-hint` no HTML. */
export function translatePage(): void {
  document.documentElement.lang = text.locale;
  const fill = (name: string, set: (element: HTMLElement, value: string) => void) => {
    document.querySelectorAll<HTMLElement>(`[data-${name}]`).forEach((element) => {
      const value = text[element.dataset[name] as keyof typeof text];
      if (typeof value !== 'string') throw new Error(`No text for ${element.dataset[name]}`);
      set(element, value);
    });
  };
  fill('text', (element, value) => (element.textContent = value));
  fill('label', (element, value) => element.setAttribute('aria-label', value));
  fill('hint', (element, value) => (element.title = value));
}
