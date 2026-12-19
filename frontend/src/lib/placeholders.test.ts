import { describe, expect, it } from 'vitest'
import { PlaceholderError, resolvePath, resolveValue, type PlaceholderContext } from './placeholders'

const context: PlaceholderContext = {
  params: { productId: '3', newPrice: '775.25', sku: 'ABC', password: 'x' },
  paramTypes: { productId: 'number', newPrice: 'number', sku: 'text', password: 'password' },
  stepBodies: [{ id: 7, version: 2, category: { id: 1 } }],
  random: 'R4ND0M',
}

describe('placeholders', () => {
  it('keeps the type of a value that is exactly one placeholder', () => {
    expect(resolveValue({ price: '{{param.newPrice}}', version: '{{step0.body.version}}' }, context)).toEqual({
      price: 775.25,
      version: 2,
    })
  })

  it('interpolates placeholders embedded in longer strings as text', () => {
    expect(resolveValue('JDL-{{random}}-{{param.sku}}', context)).toBe('JDL-R4ND0M-ABC')
  })

  it('reads nested fields of earlier responses', () => {
    expect(resolveValue('{{step0.body.category.id}}', context)).toBe(1)
  })

  it('url-encodes values inserted into paths', () => {
    expect(resolvePath('/api/v1/products?sort={{param.sku}},desc&x={{random}}', { ...context, params: { sku: 'a b' } })).toBe(
      '/api/v1/products?sort=a%20b,desc&x=R4ND0M',
    )
  })

  it('fails loudly for unknown parameters and steps that have not run', () => {
    expect(() => resolveValue('{{param.missing}}', context)).toThrow(PlaceholderError)
    expect(() => resolveValue('{{step3.body.id}}', context)).toThrow(/has not run yet/)
    expect(() => resolveValue('{{step0.body.nope}}', context)).toThrow(/has no field/)
  })

  it('leaves non-string values untouched', () => {
    expect(resolveValue({ n: 1, b: true, nil: null, list: ['{{param.productId}}'] }, context)).toEqual({
      n: 1,
      b: true,
      nil: null,
      list: [3],
    })
  })
})
