import { useEffect, useRef } from 'react';
import { useLocation } from 'react-router-dom';

export default function RouteScroll() {
  const { pathname, hash, key, state: navigationState } = useLocation();
  const state: unknown = navigationState;
  const searchSubmitted =
    typeof state === 'object' &&
    state !== null &&
    'scrollToCatalog' in state &&
    state.scrollToCatalog === true;
  const lastScroll = useRef<{ pathname: string; hash: string } | null>(null);

  useEffect(() => {
    const previous = lastScroll.current;
    if (
      previous?.pathname === pathname &&
      previous.hash === hash &&
      !searchSubmitted
    ) {
      return;
    }

    const frame = requestAnimationFrame(() => {
      if (hash) {
        const reducedMotion = window.matchMedia?.(
          '(prefers-reduced-motion: reduce)',
        )?.matches;
        document.getElementById(hash.slice(1))?.scrollIntoView({
          block: 'start',
          behavior: searchSubmitted && !reducedMotion ? 'smooth' : 'auto',
        });
      } else {
        window.scrollTo(0, 0);
      }
      // Record completed scrolls so StrictMode can safely cancel/replay effects.
      lastScroll.current = { pathname, hash };
    });

    return () => cancelAnimationFrame(frame);
  }, [pathname, hash, key, searchSubmitted]);

  return null;
}
