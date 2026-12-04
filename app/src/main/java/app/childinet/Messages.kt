package app.childinet

import android.content.Context
import app.childinet.router.RouterException
import app.childinet.router.RouterException.Reason

/** Текст ошибки для человека, на языке приложения. */
fun Throwable.describe(context: Context): String {
    val e = this as? RouterException ?: return message ?: javaClass.simpleName
    val d = e.detail.orEmpty()
    return when (e.reason) {
        Reason.Unreachable -> context.getString(R.string.err_unreachable, d)
        Reason.NotTpLink -> context.getString(R.string.err_not_tplink, d)
        Reason.WrongPassword -> d.toIntOrNull()?.let { context.getString(R.string.err_wrong_password_left, it) }
            ?: context.getString(R.string.err_wrong_password)
        Reason.LockedOut -> context.getString(R.string.err_locked)
        Reason.Busy -> context.getString(R.string.err_busy)
        Reason.LoginRejected -> context.getString(R.string.err_login_rejected, d)
        Reason.BadResponse -> context.getString(R.string.err_bad_response, d)
        Reason.RouterError -> context.getString(R.string.err_router, d)
        Reason.NoPassword -> context.getString(R.string.err_no_password)
        Reason.SessionClosed -> context.getString(R.string.err_session)
        Reason.Protocol -> context.getString(R.string.err_protocol, d)
    }
}
