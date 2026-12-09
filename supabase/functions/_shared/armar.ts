// "Armar mi pinta" del lado del servidor: copia fiel de ordenar() y analizar() de docs/armar.js,
// para que la app Android dé el mismo resultado que la web. Si cambias algo aquí, cámbialo allá (y al revés).
// Solo imports relativos (regla de _shared).
import type { Clima } from './clima.ts'
import { abrigoNecesario, armonia, CHOQUES, type Estilo, gustoPinta, type Prenda } from './motor.ts'

/** PASOS de docs/armar.js: qué grupos se eligen en cada paso. */
export const PASOS = [
  { id: 'superior', titulo: 'Arriba', pregunta: '¿Qué te pones arriba?', grupos: ['superior'], alterno: { grupos: ['completo'], texto: 'Vestido o enterizo' } },
  { id: 'inferior', titulo: 'Abajo', pregunta: '¿Y abajo?', grupos: ['inferior'] },
  { id: 'abrigo', titulo: 'Abrigo', pregunta: '¿Algo para abrigarte?', grupos: ['abrigo'], opcional: 'Sin abrigo' },
  { id: 'calzado', titulo: 'Zapatos', pregunta: '¿Qué zapatos?', grupos: ['calzado'], opcional: 'Sin zapatos' },
  { id: 'accesorio', titulo: 'Accesorios', pregunta: '¿Algún accesorio? (puedes elegir varios)', grupos: ['accesorio'], opcional: 'Sin accesorios', multiple: true },
]

export const ETIQUETA: Record<string, string> = {
  superior: 'Arriba', completo: 'Vestido / enterizo', inferior: 'Abajo', abrigo: 'Abrigo', calzado: 'Zapatos', accesorio: 'Accesorio',
}

export interface ContextoArmar {
  estilo?: Estilo | null
  objetivo?: number | null // formalidad que pide el plan (PLANES)
  coloresEvitar?: string[]
}

/**
 * ordenar() de docs/armar.js: lo que mejor combina con lo ya elegido primero; sin nada elegido,
 * favoritas y menos usadas primero. `combina` = "✨ Combina" (las 3 primeras con puntaje ≥ 1, si ya hay algo elegido).
 */
export function ordenar(lista: Prenda[], ya: Prenda[], ctx: ContextoArmar) {
  const evitar = new Set(ctx.coloresEvitar ?? [])
  const objetivo = ctx.objetivo ?? null
  return lista.map((prenda) => {
    let puntaje = 0
    if (ya.length) {
      const otras = ya.filter((q) => q.id !== prenda.id)
      if (otras.length) {
        puntaje = otras.reduce((s, q) => s + armonia(prenda.colores, q.colores), 0) / otras.length
        const media = otras.reduce((s, q) => s + q.formalidad, 0) / otras.length
        puntaje -= Math.abs(prenda.formalidad - media) * 0.3
        const estampados = otras.filter((q) => q.estampado && q.estampado !== 'liso').length
        if (estampados && prenda.estampado && prenda.estampado !== 'liso') puntaje -= 1
        puntaje += gustoPinta(ctx.estilo ?? undefined, [...otras, prenda]).valor * 0.8
      }
    }
    if (objetivo !== null && prenda.grupo !== 'accesorio') puntaje -= Math.abs(prenda.formalidad - objetivo) * 0.25
    if (prenda.colores.some((c) => evitar.has(c))) puntaje -= 0.8
    if (prenda.favorita) puntaje += 0.2
    puntaje -= prenda.veces_usada * 0.01
    return { prenda, puntaje }
  })
    .sort((a, b) => b.puntaje - a.puntaje)
    .map((o, i) => ({ ...o, puntaje: Math.round(o.puntaje * 100) / 100, combina: i < 3 && o.puntaje >= 1 && ya.length > 0 }))
}

export interface ContextoAnalisis extends ContextoArmar {
  clima?: Clima | null
  nombreDia: string // "hoy" o "el martes, 8 dic"
  textoPlan?: string | null // para.momento ?? plan en minúsculas
}

/** analizar() de docs/armar.js: análisis con reglas (colores, estampados, formalidad, clima, lluvia y estilo). */
export function analizar(piezas: Prenda[], ctx: ContextoAnalisis): string[] {
  const notas: string[] = []
  const abrigo = piezas.find((p) => p.grupo === 'abrigo')
  const calzado = piezas.find((p) => p.grupo === 'calzado')

  // colores
  let suma = 0, pares = 0
  const choques: string[] = []
  for (let i = 0; i < piezas.length; i++) {
    for (let j = i + 1; j < piezas.length; j++) {
      suma += armonia(piezas[i].colores, piezas[j].colores); pares++
      for (const a of piezas[i].colores) for (const b of piezas[j].colores) {
        if (CHOQUES.has([a, b].sort().join('|'))) choques.push(`${a} con ${b}`)
      }
    }
  }
  const color = pares ? suma / pares : 0
  if (choques.length) notas.push(`⚠️ Ojo con los colores: ${[...new Set(choques)].slice(0, 2).join(' y ')} suelen chocar.`)
  else if (color >= 1) notas.push('🎨 Los colores combinan muy bien.')
  else if (color >= 0.3) notas.push('🎨 Los colores funcionan.')
  else notas.push('🎨 Los colores no se lucen mucho juntos; un neutro (negro, blanco, beige, denim) ayudaría.')

  const evitar = (ctx.coloresEvitar ?? []).filter((c) => piezas.some((p) => p.colores.includes(c)))
  if (evitar.length) notas.push(`🙅 Incluye ${evitar.join(', ')}, que marcaste como color a evitar.`)

  // estampados
  const estampados = piezas.filter((p) => p.estampado && p.estampado !== 'liso')
  if (estampados.length > 1) notas.push(`⚠️ Hay ${estampados.length} prendas estampadas (${estampados.map((p) => p.nombre).join(', ')}); suele verse mejor una sola protagonista.`)
  else if (estampados.length === 1) notas.push(`✨ "${estampados[0].nombre}" es la protagonista; lo demás la acompaña.`)

  // formalidad
  const forms = piezas.filter((p) => p.grupo !== 'accesorio')
  if (forms.length) {
    const fMin = Math.min(...forms.map((p) => p.formalidad)), fMax = Math.max(...forms.map((p) => p.formalidad))
    if (fMax - fMin >= 2) {
      const casual = forms.find((p) => p.formalidad === fMin)!, formal = forms.find((p) => p.formalidad === fMax)!
      notas.push(`⚠️ Mezcla algo muy casual (${casual.nombre}) con algo formal (${formal.nombre}).`)
    } else {
      const media = Math.round(forms.reduce((s, p) => s + p.formalidad, 0) / forms.length)
      notas.push(`👔 Nivel: ${['', 'muy casual', 'casual', 'smart casual', 'formal', 'de gala'][media]}.`)
    }
    if (ctx.objetivo != null && ctx.textoPlan) {
      const media = forms.reduce((s, p) => s + p.formalidad, 0) / forms.length
      if (media < ctx.objetivo - 1) notas.push(`📌 Para ${ctx.textoPlan} quizá convenga algo un poco más formal.`)
      else if (media > ctx.objetivo + 1) notas.push(`📌 Para ${ctx.textoPlan} quizá quede muy formal.`)
      else notas.push(`📌 Va bien para ${ctx.textoPlan}.`)
    }
  }

  // clima
  const clima = ctx.clima
  if (clima) {
    const deDia = clima.franjas?.filter((f) => f.franja !== 'noche') ?? []
    const temp = deDia.length ? Math.min(...deDia.map((f) => f.temp_min)) : clima.temp_min
    const lluvia = deDia.length ? Math.max(...deDia.map((f) => f.lluvia_prob)) : clima.lluvia_prob
    const necesario = abrigoNecesario(temp)!
    const base = piezas.filter((p) => ['superior', 'completo', 'inferior'].includes(p.grupo))
    const total = (base.length ? Math.max(...base.map((p) => p.calidez)) : 0) + (abrigo ? abrigo.calidez * 0.7 : 0)
    if (total < necesario - 1) notas.push(`🥶 Podría darte frío: ${ctx.nombreDia} la mínima es ${temp}°C${abrigo ? '' : '. Agrega un abrigo'}.`)
    else if (total > necesario + 1.5) notas.push(`🥵 Podría darte calor con ${clima.temp_max}°C de máxima.`)
    else notas.push(`🌤️ Va bien con el clima de ${ctx.nombreDia} (${clima.temp_min}–${clima.temp_max}°C).`)
    if (lluvia >= 50) {
      if (calzado?.apta_lluvia || abrigo?.apta_lluvia) notas.push(`☔ Hay ${lluvia}% de lluvia y llevas algo que la aguanta.`)
      else notas.push(`☔ Hay ${lluvia}% de probabilidad de lluvia y nada de esto es para lluvia.`)
    }
  }
  if (!calzado) notas.push('👟 No elegiste zapatos.')

  // estilo aprendido
  const gusto = gustoPinta(ctx.estilo ?? undefined, piezas)
  if (gusto.parecida) notas.push('💜 Va con tu estilo: se parece a pintas que te han gustado.')
  else if (gusto.valor <= -0.35) notas.push('🤔 Es distinta a lo que sueles elegir; si te gusta, guárdala y la app aprende.')
  return notas
}

/** La pregunta que la web le manda al asistente en opinarIA() de docs/armar.js. */
export function preguntaOpinion(piezas: Prenda[], ctx: ContextoAnalisis & { descripcionEstilo?: string; momento?: string | null; plan?: string | null; conFecha?: boolean }) {
  const describir = (p: Prenda) => `- ${ETIQUETA[p.grupo] ?? p.grupo}: ${p.nombre} (${p.categoria}; colores: ${p.colores.join(', ') || 'sin dato'}; ` +
    `estampado: ${p.estampado}; formalidad ${p.formalidad}/5; calidez ${p.calidez}/5${p.apta_lluvia ? '; apta para lluvia' : ''})`
  const clima = ctx.clima
  const climaTxt = clima ? `Clima de ${ctx.nombreDia} en ${clima.ciudad}: ${clima.temp_min}–${clima.temp_max}°C, lluvia hasta ${clima.lluvia_prob}%.` : ''
  return [
    'Armé esta pinta yo misma/o y quiero tu opinión sincera. No me propongas otra pinta completa: solo dime qué tal está y, si hace falta, un cambio puntual con una prenda que yo tenga.',
    ...piezas.map(describir),
    ctx.conFecha ? `Es para ${ctx.nombreDia}${ctx.momento ? `: ${ctx.momento}` : ''}${ctx.plan ? ` (plan: ${ctx.plan})` : ''}.` : '',
    climaTxt,
    ctx.descripcionEstilo ? `Lo que la app sabe de mi estilo: ${ctx.descripcionEstilo}` : '',
    'Responde en 4 a 6 líneas: si combina y por qué, si va con el clima, para qué ocasiones sirve y un consejo concreto.',
  ].filter(Boolean).join('\n')
}
