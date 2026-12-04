import type { Session } from '@supabase/supabase-js'
import { createContext, useContext, useEffect, useState, type ReactNode } from 'react'

import { supabase } from './supabase'

type Estado = { session: Session | null; cargando: boolean }
const Contexto = createContext<Estado>({ session: null, cargando: true })

/** Mantiene la sesión de Supabase disponible para toda la app. */
export function SesionProvider({ children }: { children: ReactNode }) {
  const [estado, setEstado] = useState<Estado>({ session: null, cargando: true })

  useEffect(() => {
    supabase.auth.getSession().then(({ data }) => setEstado({ session: data.session, cargando: false }))
    const { data } = supabase.auth.onAuthStateChange((_evento, session) => setEstado({ session, cargando: false }))
    return () => data.subscription.unsubscribe()
  }, [])

  return <Contexto.Provider value={estado}>{children}</Contexto.Provider>
}

export const useSesion = () => useContext(Contexto)
