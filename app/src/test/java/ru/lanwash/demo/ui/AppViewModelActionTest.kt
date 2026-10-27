package ru.lanwash.demo.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import java.lang.reflect.Proxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.lanwash.demo.data.SettingsStore
import ru.lanwash.demo.data.TestSessionCipher
import ru.lanwash.demo.domain.AppSnapshot
import ru.lanwash.demo.domain.LanWashRepository
import ru.lanwash.demo.notifications.ReminderCoordinator

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class AppViewModelActionTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = ViewModelStore()
    private lateinit var vm: AppViewModel

    @Before fun prepare() {
        Dispatchers.setMain(dispatcher)
        val snapshots = MutableStateFlow(AppSnapshot())
        val repo = Proxy.newProxyInstance(LanWashRepository::class.java.classLoader, arrayOf(LanWashRepository::class.java)) { _, method, _ ->
            when (method.name) {
                "getSnapshot" -> snapshots
                "getSubmittedApplicationIds" -> MutableStateFlow(emptySet<String>())
                "getFavoriteWashIds" -> MutableStateFlow(emptySet<String>())
                "getCheckoutUrls" -> emptyFlow<String>()
                else -> error("Unexpected repository call: ${method.name}")
            }
        } as LanWashRepository
        val context = ApplicationProvider.getApplicationContext<Context>()
        vm = AppViewModel(repo, ReminderCoordinator(context, SettingsStore(context, TestSessionCipher)))
        store.put("test", vm)
    }

    @After fun finish() { store.clear(); Dispatchers.resetMain() }

    @Test fun secondTapCannotRunTheMutationAndSuccessWaitsForCommit() = runTest(dispatcher) {
        val commit = CompletableDeferred<Unit>()
        var mutations = 0
        var closed = false
        assertTrue(vm.action(onSuccess = { closed = true }) { mutations++; commit.await() })
        assertTrue(vm.loading.value)
        assertFalse(vm.action { mutations++ })
        assertFalse(vm.error.value.isNullOrBlank())
        runCurrent()
        assertEquals(1, mutations)
        assertFalse(closed)
        commit.complete(Unit)
        runCurrent()
        assertTrue(closed)
        assertFalse(vm.loading.value)
    }

    @Test fun repositoryErrorRetainsTheFormAndRetryCanSucceed() = runTest(dispatcher) {
        var closed = false
        vm.action(onSuccess = { closed = true }) { error("Телефон уже используется") }
        runCurrent()
        assertFalse(closed)
        assertEquals("Телефон уже используется", vm.error.value)
        assertFalse(vm.loading.value)
        vm.action(onSuccess = { closed = true }) { }
        runCurrent()
        assertTrue(closed)
        assertNull(vm.error.value)
    }

    @Test fun cancellationDoesNotReportFailureOrCloseTheForm() = runTest(dispatcher) {
        var closed = false
        vm.action(onSuccess = { closed = true }) { throw CancellationException("Screen destroyed") }
        runCurrent()
        assertFalse(closed)
        assertNull(vm.error.value)
        assertFalse(vm.loading.value)
        vm.action(onSuccess = { closed = true }) { }
        runCurrent()
        assertTrue(closed)
    }
}
