import { createClient } from 'https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2/+esm'
import { SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY } from './config.js'

export const supabase = createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY)
export const URL_MCP = `${SUPABASE_URL}/functions/v1/mcp`

export const $ = (sel, raiz = document) => raiz.querySelector(sel)

export function mensaje(el, texto, tipo = 'error') {
  el.textContent = texto
  el.className = `msg ${tipo}`
  el.hidden = !texto
}

/**
 * Pinta el formulario de entrar / crear cuenta / recuperar contraseña dentro de `contenedor`.
 * Llama a `alEntrar(session)` cuando hay sesión.
 */
export function montarLogin(contenedor, alEntrar) {
  contenedor.innerHTML = `
    <div class="tabs" role="tablist">
      <button type="button" class="tab activo" data-modo="entrar">Entrar</button>
      <button type="button" class="tab" data-modo="registro">Crear cuenta</button>
    </div>
    <form id="form-auth" novalidate>
      <label class="solo-registro" hidden>Apodo<input name="apodo" autocomplete="nickname" placeholder="¿Cómo te llamamos?"></label>
      <label>Correo<input name="email" type="email" autocomplete="email" required></label>
      <label class="no-recuperar">Contraseña<input name="password" type="password" autocomplete="current-password" minlength="8" required></label>
      <p class="msg" hidden></p>
      <button type="submit" class="primario">Entrar</button>
    </form>
    <button type="button" class="enlace" id="btn-olvide">Olvidé mi contraseña</button>
    <div class="separador"><span>o</span></div>
    <button type="button" class="google" id="btn-google">
      <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden="true"><path fill="#FFC107" d="M43.6 20.5H42V20H24v8h11.3C33.7 32.7 29.2 36 24 36c-6.6 0-12-5.4-12-12s5.4-12 12-12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 12.9 4 4 12.9 4 24s8.9 20 20 20 20-8.9 20-20c0-1.3-.1-2.4-.4-3.5z"/><path fill="#FF3D00" d="m6.3 14.7 6.6 4.8C14.7 15.1 19 12 24 12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 16.3 4 9.7 8.3 6.3 14.7z"/><path fill="#4CAF50" d="M24 44c5.2 0 9.9-2 13.4-5.2l-6.2-5.2C29.2 35.1 26.7 36 24 36c-5.2 0-9.6-3.3-11.3-8l-6.5 5C9.5 39.6 16.2 44 24 44z"/><path fill="#1976D2" d="M43.6 20.5H42V20H24v8h11.3c-.8 2.2-2.2 4.2-4.1 5.6l6.2 5.2C37 39.2 44 34 44 24c0-1.3-.1-2.4-.4-3.5z"/></svg>
      Continuar con Google
    </button>`

  const form = $('#form-auth', contenedor)
  const msg = $('.msg', form)
  const boton = $('button[type=submit]', form)
  let modo = 'entrar'

  const ponerModo = (m) => {
    modo = m
    contenedor.querySelectorAll('.tab').forEach((t) => t.classList.toggle('activo', t.dataset.modo === m))
    $('.solo-registro', form).hidden = m !== 'registro'
    $('.no-recuperar', form).hidden = m === 'recuperar'
    form.password.required = m !== 'recuperar'
    form.password.autocomplete = m === 'registro' ? 'new-password' : 'current-password'
    boton.textContent = { entrar: 'Entrar', registro: 'Crear cuenta', recuperar: 'Enviar enlace' }[m]
    mensaje(msg, '')
  }
  contenedor.querySelectorAll('.tab').forEach((t) => t.addEventListener('click', () => ponerModo(t.dataset.modo)))
  $('#btn-olvide', contenedor).addEventListener('click', () => ponerModo('recuperar'))
  form.addEventListener('input', () => mensaje(msg, ''))

  form.addEventListener('submit', async (e) => {
    e.preventDefault()
    const email = form.email.value.trim()
    const password = form.password.value
    if (!email || !form.email.checkValidity()) return mensaje(msg, 'Escribe un correo válido.')
    if (modo !== 'recuperar' && password.length < 8) return mensaje(msg, 'La contraseña debe tener al menos 8 caracteres.')

    boton.disabled = true
    try {
      if (modo === 'entrar') {
        const { data, error } = await supabase.auth.signInWithPassword({ email, password })
        if (error) throw error
        alEntrar(data.session)
      } else if (modo === 'registro') {
        const { data, error } = await supabase.auth.signUp({
          email, password,
          options: { data: { apodo: form.apodo.value.trim() }, emailRedirectTo: location.href },
        })
        if (error) throw error
        if (data.session) alEntrar(data.session)
        else mensaje(msg, 'Te enviamos un correo para confirmar tu cuenta. Ábrelo y vuelve aquí.', 'ok')
      } else {
        const { error } = await supabase.auth.resetPasswordForEmail(email, { redirectTo: new URL('./', import.meta.url).href })
        if (error) throw error
        mensaje(msg, 'Si el correo existe, te llegará un enlace para cambiar la contraseña.', 'ok')
      }
    } catch (err) {
      mensaje(msg, traducir(err.message))
    } finally {
      boton.disabled = false
    }
  })

  $('#btn-google', contenedor).addEventListener('click', async () => {
    const { error } = await supabase.auth.signInWithOAuth({ provider: 'google', options: { redirectTo: location.href } })
    if (error) mensaje(msg, traducir(error.message))
  })
}

export function traducir(m = '') {
  if (/invalid login credentials/i.test(m)) return 'Correo o contraseña incorrectos.'
  if (/email not confirmed/i.test(m)) return 'Primero confirma tu correo con el enlace que te enviamos.'
  if (/already registered/i.test(m)) return 'Ese correo ya tiene cuenta. Usa "Entrar".'
  if (/rate limit/i.test(m)) return 'Demasiados intentos. Espera un momento y vuelve a intentar.'
  if (/password/i.test(m) && /least/i.test(m)) return 'La contraseña es muy corta.'
  return m || 'Algo salió mal. Intenta de nuevo.'
}
