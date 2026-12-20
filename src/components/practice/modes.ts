export type PracticeModeKey =
  | 'read'
  | 'typing'
  | 'speech'
  | 'reference'
  | 'build'
  | 'first-letter'
  | 'eraser'
  | 'scramble'
  | 'listen'
  | 'immersed';

export const PRACTICE_MODE_LABELS: Record<PracticeModeKey, string> = {
  read: 'Recall',
  typing: 'Type',
  speech: 'Recite',
  reference: 'Find the reference',
  build: 'Build a passage',
  'first-letter': 'First letters',
  eraser: 'Fill the blanks',
  scramble: 'Word order',
  listen: 'Listen',
  immersed: 'Immerse',
};

export const IS_LEARNING_MODE: Record<PracticeModeKey, boolean> = {
  read: false,
  typing: false,
  speech: false,
  reference: false,
  build: true,
  'first-letter': true,
  eraser: true,
  scramble: true,
  listen: true,
  immersed: true,
};
