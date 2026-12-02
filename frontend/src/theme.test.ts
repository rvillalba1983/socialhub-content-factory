import { describe, expect, it } from 'vitest'
import html from '../index.html?raw'

// El tema oscuro es fijo (decisión 105): no depende de la configuración del sistema ni del navegador.
describe('tema oscuro fijo', () => {
  it('la página se declara siempre oscura', () => {
    expect(html).toMatch(/<html[^>]*data-theme="dark"/)
    expect(html).toMatch(/<meta name="color-scheme" content="dark"/)
  })
})
