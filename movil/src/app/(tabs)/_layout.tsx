import { NativeTabs } from 'expo-router/native-tabs'

import { useTema } from '@/constants/theme'

export default function Pestanas() {
  const t = useTema()
  return (
    <NativeTabs tintColor={t.acento} backgroundColor={t.tarjeta} labelStyle={{ selected: { color: t.acento } }}>
      <NativeTabs.Trigger name="index">
        <NativeTabs.Trigger.Label>Hoy</NativeTabs.Trigger.Label>
        <NativeTabs.Trigger.Icon sf="sun.max.fill" md="wb_sunny" />
      </NativeTabs.Trigger>
      <NativeTabs.Trigger name="armario">
        <NativeTabs.Trigger.Label>Armario</NativeTabs.Trigger.Label>
        <NativeTabs.Trigger.Icon sf="hanger" md="checkroom" />
      </NativeTabs.Trigger>
      <NativeTabs.Trigger name="asistente">
        <NativeTabs.Trigger.Label>Asistente</NativeTabs.Trigger.Label>
        <NativeTabs.Trigger.Icon sf="sparkles" md="auto_awesome" />
      </NativeTabs.Trigger>
      <NativeTabs.Trigger name="ajustes">
        <NativeTabs.Trigger.Label>Ajustes</NativeTabs.Trigger.Label>
        <NativeTabs.Trigger.Icon sf="gearshape.fill" md="settings" />
      </NativeTabs.Trigger>
    </NativeTabs>
  )
}
