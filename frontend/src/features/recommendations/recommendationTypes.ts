import type { BookResponse } from '../../api/contracts';
import type { Book } from '../../types/book';

export type ReadingScope = 'guest' | `account:${number}`;

export type RecommendationResponse = {
  mode: 'PERSONALIZED' | 'DISCOVERY';
  items: { book: BookResponse; reason: string }[];
};

export type RecommendationView = {
  mode: RecommendationResponse['mode'];
  items: { book: Book; reason: string }[];
};
