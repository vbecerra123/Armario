// "Eliminar mi cuenta": borra para siempre la cuenta de la persona que llama, sus fotos y todos sus datos
// (Ley 1581 de 2012: derecho a suprimir los datos personales).
// Recibe { confirmar: "ELIMINAR" } con el token de la persona. Devuelve { eliminada: true } o { error, codigo }.
//
// Orden: 1) valida la sesión, 2) borra las fotos de su carpeta en Storage, 3) borra el usuario de Auth.
// Al borrar el usuario, la base borra en cascada su perfil, prendas, outfits, días, sugerencias, usos y usos_ia.
// Usa la llave secreta del proyecto, que Supabase pone sola en la función (SUPABASE_SECRET_KEYS o SUPABASE_SERVICE_ROLE_KEY).
import 'jsr:@supabase/functions-js/edge-runtime.d.ts'

const URL_BASE = Deno.env.get('SUPABASE_URL')!
const BUCKET = 'prendas'

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}

class ErrorHttp extends Error {
  constructor(public estado: number, public codigo: string, mensaje: string) { super(mensaje) }
}

const responder = (cuerpo: unknown, estado = 200) =>
  new Response(JSON.stringify(cuerpo), { status: estado, headers: { ...CORS, 'Content-Type': 'application/json' } })

/** Llave con permisos de administrador. Nunca sale de la función. */
function llaveSecreta(): string | undefined {
  const nuevas = Deno.env.get('SUPABASE_SECRET_KEYS')
  if (nuevas) {
    try {
      const j = JSON.parse(nuevas)
      const v = typeof j === 'string' ? j : j.default ?? Object.values(j)[0]
      if (typeof v === 'string' && v) return v
    } catch { if (nuevas.startsWith('sb_secret_')) return nuevas }
  }
  return Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')
}

/** Cabeceras de administrador: las llaves nuevas (sb_secret_) van solo en apikey; las JWT viejas, también como Bearer. */
function comoAdmin(llave: string): Record<string, string> {
  return llave.startsWith('sb_secret_') ? { apikey: llave } : { apikey: llave, Authorization: `Bearer ${llave}` }
}

/** Borra todo lo que hay en la carpeta de la persona (incluye subcarpetas, por si acaso). */
async function borrarFotos(admin: Record<string, string>, carpeta: string) {
  const rutas: string[] = []
  const pendientes = [carpeta]
  while (pendientes.length) {
    const prefijo = pendientes.pop()!
    for (let offset = 0; ; offset += 1000) {
      const r = await fetch(`${URL_BASE}/storage/v1/object/list/${BUCKET}`, {
        method: 'POST',
        headers: { ...admin, 'Content-Type': 'application/json' },
        body: JSON.stringify({ prefix: prefijo, limit: 1000, offset }),
      })
      if (!r.ok) throw new Error(`listar fotos ${r.status}: ${(await r.text()).slice(0, 200)}`)
      const items = await r.json() as { name: string; id: string | null }[]
      for (const it of items) {
        if (it.id === null) pendientes.push(`${prefijo}/${it.name}`) // es una carpeta
        else rutas.push(`${prefijo}/${it.name}`)
      }
      if (items.length < 1000) break
    }
  }
  for (let i = 0; i < rutas.length; i += 500) {
    const r = await fetch(`${URL_BASE}/storage/v1/object/${BUCKET}`, {
      method: 'DELETE',
      headers: { ...admin, 'Content-Type': 'application/json' },
      body: JSON.stringify({ prefixes: rutas.slice(i, i + 500) }),
    })
    if (!r.ok) throw new Error(`borrar fotos ${r.status}: ${(await r.text()).slice(0, 200)}`)
    await r.body?.cancel()
  }
  return rutas.length
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: CORS })
  try {
    if (req.method !== 'POST') throw new ErrorHttp(405, 'metodo', 'Usa POST.')
    const token = req.headers.get('Authorization')?.replace(/^Bearer\s+/i, '')
    const apikey = req.headers.get('apikey') ?? Deno.env.get('SUPABASE_ANON_KEY') ?? ''
    if (!token) throw new ErrorHttp(401, 'sin_sesion', 'Inicia sesión para eliminar tu cuenta.')
    const cuerpo = await req.json().catch(() => null)
    if (cuerpo?.confirmar !== 'ELIMINAR') throw new ErrorHttp(400, 'sin_confirmar', 'Escribe ELIMINAR para confirmar.')

    // quién es: siempre a partir de su propio token, nunca de un id que mande el navegador
    const r = await fetch(`${URL_BASE}/auth/v1/user`, { headers: { apikey, Authorization: `Bearer ${token}` } })
    if (!r.ok) { await r.body?.cancel(); throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.') }
    const usuario = await r.json() as { id?: string }
    const id = usuario.id
    if (!id || !/^[0-9a-f-]{36}$/i.test(id)) throw new ErrorHttp(401, 'sin_sesion', 'Tu sesión venció. Vuelve a entrar.')

    const llave = llaveSecreta()
    if (!llave) throw new ErrorHttp(503, 'sin_llave', 'No se puede eliminar la cuenta ahora. Escríbenos para hacerlo a mano.')
    const admin = comoAdmin(llave)

    const fotos = await borrarFotos(admin, id)
    const borrar = await fetch(`${URL_BASE}/auth/v1/admin/users/${id}`, { method: 'DELETE', headers: admin })
    if (!borrar.ok) throw new Error(`borrar usuario ${borrar.status}: ${(await borrar.text()).slice(0, 200)}`)
    await borrar.body?.cancel()
    console.log('cuenta eliminada', JSON.stringify({ fotos }))
    return responder({ eliminada: true })
  } catch (e) {
    if (e instanceof ErrorHttp) return responder({ error: e.message, codigo: e.codigo }, e.estado)
    console.error(e)
    return responder({ error: 'No se pudo eliminar la cuenta. Intenta de nuevo.', codigo: 'interno' }, 500)
  }
})
