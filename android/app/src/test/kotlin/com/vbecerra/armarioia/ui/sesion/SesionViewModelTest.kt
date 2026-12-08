package com.vbecerra.armarioia.ui.sesion

import com.vbecerra.armarioia.datos.EstadoSesion
import com.vbecerra.armarioia.datos.Sesion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SesionViewModelTest {

    private val dentro = EstadoSesion.Dentro("ana@correo.com")
    private val flujo = MutableStateFlow<EstadoSesion>(EstadoSesion.Cargando)
    private val sesion = object : Sesion {
        override val estado = flujo
        override suspend fun entrar(correo: String, contrasena: String) = Unit
        override suspend fun crearCuenta(apodo: String, correo: String, contrasena: String) = true
        override suspend fun enviarRecuperacion(correo: String) = Unit
        override suspend fun salir() { flujo.value = EstadoSesion.Fuera }
    }

    @Before fun antes() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun despues() = Dispatchers.resetMain()

    @Test
    fun `volver a cargar la sesion con la persona dentro no la saca de la app`() = runTest {
        val vm = SesionViewModel(sesion)
        assertEquals(EstadoSesion.Cargando, vm.estado.value)
        flujo.value = dentro
        assertEquals(dentro, vm.estado.value)
        flujo.value = EstadoSesion.Cargando // al volver de la cámara
        assertEquals(dentro, vm.estado.value)
        flujo.value = dentro
        assertEquals(dentro, vm.estado.value)
    }

    @Test
    fun `cerrar sesion si saca de la app`() = runTest {
        val vm = SesionViewModel(sesion)
        flujo.value = dentro
        vm.salir()
        assertEquals(EstadoSesion.Fuera, vm.estado.value)
        flujo.value = EstadoSesion.Cargando
        assertEquals(EstadoSesion.Cargando, vm.estado.value)
    }
}
