import { useState } from 'react';
import type { ReadingScope } from './recommendationTypes';

const storageKey = (scope: ReadingScope) =>
  `ecobook-reading-preferences:${scope}`;

function readPreferences(scope: ReadingScope | null): number[] {
  if (!scope) return [];
  try {
    const raw = localStorage.getItem(storageKey(scope));
    if (raw === null) return [];
    const value: unknown = JSON.parse(raw);
    if (
      !Array.isArray(value) ||
      value.length > 3 ||
      value.some(
        (id) => !Number.isSafeInteger(id) || typeof id !== 'number' || id <= 0,
      ) ||
      new Set(value).size !== value.length
    ) {
      return [];
    }
    return [...value].sort((a: number, b: number) => a - b);
  } catch {
    return [];
  }
}

function normalize(ids: number[]) {
  return [...new Set(ids.filter((id) => Number.isSafeInteger(id) && id > 0))]
    .sort((a, b) => a - b)
    .slice(0, 3);
}

export function useReadingPreferences(scope: ReadingScope | null): {
  categoryIds: number[];
  save: (ids: number[]) => void;
} {
  const [snapshot, setSnapshot] = useState(() => ({
    scope,
    categoryIds: readPreferences(scope),
  }));
  const categoryIds =
    snapshot.scope === scope ? snapshot.categoryIds : readPreferences(scope);
  if (snapshot.scope !== scope) {
    setSnapshot({ scope, categoryIds });
  }

  return {
    categoryIds,
    save: (ids) => {
      if (!scope) return;
      const next = normalize(ids);
      try {
        localStorage.setItem(storageKey(scope), JSON.stringify(next));
      } catch {
        // Keep the selection available in memory when browser storage is blocked.
      }
      setSnapshot({ scope, categoryIds: next });
    },
  };
}
