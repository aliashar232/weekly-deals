package ca.weeklydeals.app.data.admin

import ca.weeklydeals.app.data.auth.AdminMfaRepository
import ca.weeklydeals.app.data.auth.FirebaseAdminMfaRepository
import ca.weeklydeals.app.data.auth.UnavailableAdminMfaRepository
import ca.weeklydeals.app.data.firebase.FirebaseClients

/** Builds the admin-side repositories; `AppContainer` calls these with its Firebase clients. */
object AdminModule {
    fun createRepository(clients: FirebaseClients?): AdminRepository =
        clients?.let { FirestoreAdminRepository(it.firestore, it.functions) } ?: UnavailableAdminRepository

    fun createMfaRepository(clients: FirebaseClients?): AdminMfaRepository =
        clients?.let { FirebaseAdminMfaRepository(it.auth, it.firestore) } ?: UnavailableAdminMfaRepository
}
