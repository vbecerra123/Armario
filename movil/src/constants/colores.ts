// Colores de ropa: los mismos nombres que usan la web, el motor y Claude.
export const COLORES: Record<string, string> = {
  negro: '#1d1d1d', blanco: '#ffffff', gris: '#9a9a9a', beige: '#d9c7a7', crema: '#f2e8d0', hueso: '#ece4d4',
  camel: '#b8864f', 'café': '#6b4426', kaki: '#a39a6b', 'azul marino': '#1f2d52', azul: '#2f6fd1', denim: '#4a6a93',
  celeste: '#9cc8ec', verde: '#2f8a4b', 'verde oliva': '#6b6b2f', rojo: '#c62828', vinotinto: '#6d1a2a',
  rosado: '#f2a7bf', lila: '#c3a6e0', morado: '#6a3d9a', amarillo: '#f3d33b', mostaza: '#c9a227',
  naranja: '#ef7d22', terracota: '#c0603d', dorado: '#c9a64b', plateado: '#c4c7cc',
}

export const ESTAMPADOS = ['liso', 'rayas', 'cuadros', 'flores', 'puntos', 'animal print', 'gráfico', 'otro']
export const FORMALIDAD = ['Muy casual', 'Casual', 'Smart casual', 'Formal', 'Gala']
export const CALIDEZ = ['Muy fresca', 'Fresca', 'Normal', 'Abriga', 'Muy abrigada']
export const ESTADOS: [string, string][] = [
  ['disponible', 'Disponible'], ['lavanderia', 'En lavandería'], ['prestada', 'Prestada'], ['archivada', 'Archivada (ya no la uso)'],
]
export const GRUPOS: [string, string][] = [
  ['superior', 'Arriba'], ['inferior', 'Abajo'], ['completo', 'Vestidos y enterizos'], ['abrigo', 'Abrigos'],
  ['calzado', 'Calzado'], ['accesorio', 'Accesorios'], ['pijama', 'Pijamas'], ['deporte', 'Deporte'],
]
