import { beforeEach } from 'vitest'

if (typeof window !== 'undefined') {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: (query: string) => ({
      matches: false,
      media: query,
      onchange: null,
      addListener: () => {},
      removeListener: () => {},
      addEventListener: () => {},
      removeEventListener: () => {},
      dispatchEvent: () => false,
    }),
  })

  window.scrollTo = () => {}
}

if (typeof document !== 'undefined') {
  if (!('timeline' in document)) {
    Object.defineProperty(document, 'timeline', {
      configurable: true,
      value: { currentTime: 0 },
    })
  }
  if (typeof document.getAnimations !== 'function') {
    document.getAnimations = () => []
  }
}

if (typeof Element !== 'undefined') {
  Element.prototype.scrollTo = () => {}
  if (typeof Element.prototype.getAnimations !== 'function') {
    Element.prototype.getAnimations = () => []
  }
  if (typeof Element.prototype.animate !== 'function') {
    Element.prototype.animate = (() => ({
      cancel: () => {},
      finish: () => {},
      pause: () => {},
      play: () => {},
      commitStyles: () => {},
      playState: 'finished',
      startTime: 0,
      onfinish: null,
      finished: Promise.resolve(),
    })) as unknown as typeof Element.prototype.animate
  }
}

class ResizeObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
}

class IntersectionObserverStub {
  observe() {}
  unobserve() {}
  disconnect() {}
  takeRecords() {
    return []
  }
}

Object.defineProperty(globalThis, 'ResizeObserver', {
  writable: true,
  configurable: true,
  value: ResizeObserverStub,
})

Object.defineProperty(globalThis, 'IntersectionObserver', {
  writable: true,
  configurable: true,
  value: IntersectionObserverStub,
})

if (typeof HTMLCanvasElement !== 'undefined') {
  HTMLCanvasElement.prototype.getContext = (() => null) as unknown as typeof HTMLCanvasElement.prototype.getContext
}

if (typeof URL !== 'undefined') {
  if (typeof URL.createObjectURL !== 'function') {
    URL.createObjectURL = () => 'blob:jsdom-stub'
  }
  if (typeof URL.revokeObjectURL !== 'function') {
    URL.revokeObjectURL = () => {}
  }
}

beforeEach(() => {
  localStorage.clear()
})
