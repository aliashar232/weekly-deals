package ca.weeklydeals.app.data.auth

import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.HttpsCallableResult
import io.mockk.every
import io.mockk.mockk

// These Firebase types have Kotlin-internal constructors, so tests mock them.

fun firestoreError(errorCode: FirebaseFirestoreException.Code, errorCause: Throwable? = null): FirebaseFirestoreException =
    mockk(relaxed = true) {
        every { code } returns errorCode
        every { cause } returns errorCause
    }

fun functionsError(errorCode: FirebaseFunctionsException.Code, errorCause: Throwable? = null): FirebaseFunctionsException =
    mockk(relaxed = true) {
        every { code } returns errorCode
        every { cause } returns errorCause
    }

fun callableResult(): HttpsCallableResult = mockk(relaxed = true)
