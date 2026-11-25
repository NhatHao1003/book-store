const dom = (globalThis as typeof globalThis & { jsdom?: { window: Window } }).jsdom;

// Vitest may retain Node's unavailable localStorage instead of jsdom's storage.
if (dom) {
  Object.defineProperty(globalThis, 'localStorage', {
    value: dom.window.localStorage,
    configurable: true,
    writable: true,
  });
}
