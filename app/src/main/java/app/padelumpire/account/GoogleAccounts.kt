package app.padelumpire.account

import android.app.Activity
import android.util.Base64
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import app.padelumpire.engine.Player
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import org.json.JSONObject

/**
 * Google sign-in for players on this phone, using Android Credential Manager.
 * It only identifies who is playing (name, email, photo). Nothing is sent to any server of ours:
 * there is no backend. Requires a free OAuth "Web client ID" from Google Cloud (see README).
 */
object GoogleAccounts {
    sealed interface Result {
        data class Ok(val player: Player) : Result
        data class Failed(val message: String) : Result
        data object Cancelled : Result
    }

    suspend fun signIn(activity: Activity, webClientId: String): Result {
        if (webClientId.isBlank()) return Result.Failed(
            "Add your Google OAuth Web client ID in Settings › Players & Google sign-in first (README explains the 5-minute setup).",
        )
        val option = GetSignInWithGoogleOption.Builder(webClientId.trim()).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val res = CredentialManager.create(activity).getCredential(activity, request)
            val c = res.credential
            if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val g = GoogleIdTokenCredential.createFrom(c.data)
                Result.Ok(
                    Player(
                        name = g.displayName ?: g.givenName ?: g.id,
                        email = g.id,
                        photoUrl = g.profilePictureUri?.toString(),
                        googleId = subject(g.idToken) ?: g.id,
                    ),
                )
            } else Result.Failed("Unexpected credential type")
        } catch (e: GetCredentialCancellationException) {
            Result.Cancelled
        } catch (e: GetCredentialException) {
            Result.Failed(e.message ?: e.type)
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun subject(idToken: String): String? = runCatching {
        val payload = idToken.split('.')[1]
        JSONObject(String(Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))).optString("sub")
    }.getOrNull()?.ifBlank { null }

    suspend fun signOutAll(activity: Activity) {
        runCatching { CredentialManager.create(activity).clearCredentialState(androidx.credentials.ClearCredentialStateRequest()) }
    }
}
