// @vitest-environment jsdom
import { cleanup, renderHook, act } from '@testing-library/react';
import { afterEach, describe, expect, it } from 'vitest';
import { useReadingPreferences } from './useReadingPreferences';

afterEach(() => {
  cleanup();
  localStorage.clear();
});

describe('useReadingPreferences', () => {
  it('isolates preferences by scope and immediately switches values', () => {
    localStorage.setItem('ecobook-reading-preferences:guest', '[10]');
    localStorage.setItem('ecobook-reading-preferences:account:1', '[20]');
    localStorage.setItem('ecobook-reading-preferences:account:2', '[30]');
    const { result, rerender } = renderHook(
      ({ scope }) => useReadingPreferences(scope),
      { initialProps: { scope: 'guest' as 'guest' | 'account:1' | 'account:2' } },
    );

    expect(result.current.categoryIds).toEqual([10]);
    rerender({ scope: 'account:1' });
    expect(result.current.categoryIds).toEqual([20]);
    rerender({ scope: 'account:2' });
    expect(result.current.categoryIds).toEqual([30]);
    rerender({ scope: 'guest' });
    expect(result.current.categoryIds).toEqual([10]);
  });

  it('normalizes saves and tolerates invalid stored data', () => {
    localStorage.setItem('ecobook-reading-preferences:guest', '[1,1,-2]');
    const { result } = renderHook(() => useReadingPreferences('guest'));
    expect(result.current.categoryIds).toEqual([]);
    act(() => result.current.save([3, 1, 2, 4]));
    expect(result.current.categoryIds).toEqual([1, 2, 3]);
    expect(localStorage.getItem('ecobook-reading-preferences:guest')).toBe(
      '[1,2,3]',
    );
  });
});
