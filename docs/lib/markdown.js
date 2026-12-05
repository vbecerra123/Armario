// Markdown mínimo y seguro para las respuestas de la IA: primero escapa todo el HTML,
// después agrega solo negritas, cursivas, listas y párrafos. Nunca se inserta HTML del modelo.
export function markdown(texto) {
  const escapar = (s) => s.replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c])
  const enLinea = (s) => escapar(s).replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>').replace(/(^|\W)\*(?!\s)(.+?)\*(?=\W|$)/g, '$1<em>$2</em>')
  let html = '', lista = null
  const cerrar = () => { if (lista) { html += `</${lista}>`; lista = null } }
  for (const linea of texto.split('\n')) {
    const vineta = linea.match(/^\s*[-*•]\s+(.*)/), numero = linea.match(/^\s*\d+[.)]\s+(.*)/)
    if (vineta || numero) {
      const tipo = vineta ? 'ul' : 'ol'
      if (lista !== tipo) { cerrar(); html += `<${tipo}>`; lista = tipo }
      html += `<li>${enLinea((vineta ?? numero)[1])}</li>`
    } else if (linea.trim()) {
      cerrar()
      html += `<p>${enLinea(linea.replace(/^#+\s*/, ''))}</p>`
    } else cerrar()
  }
  cerrar()
  return html
}
