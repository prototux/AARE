package net.prototux.aare.service

import kotlinx.coroutines.flow.update
import net.prototux.aare.R
import net.prototux.aare.link.PhoneRefused

/**
 * Says to unplug the cable and plug it in again after a car on USB refused the phone's certificate: most of these cars
 * don't answer on that connection any more, whatever is offered next (#432, #626). Shown while the retries go on, until
 * the cable is out ([UsbConnection] hears of it), a car connects ([CurrentSession] clears it then) or the user disconnects.
 */
internal class ReplugNotice(shared: ServiceShared) : ServicePart(shared) {
    /** [text]: what to do, one of [replugAdvice]'s. */
    fun show(text: String) {
        state.update { it.copy(replug = text) }
        notifications.showOngoing(state.value.status)
    }

    fun clear() {
        if (state.value.replug == null) return
        state.update { it.copy(replug = null) }
        notifications.showOngoing(state.value.status)
    }
}

/**
 * What to do with the cable after [refusal], or null for nothing: only for a car on USB that said no. One that only hung
 * up may just have lost its link. [sameNext]: there is no other certificate to offer, so one has to be downloaded first;
 * not when the car minds the dates, as its clock is the likelier problem.
 */
internal fun replugAdvice(kind: LinkKind?, refusal: PhoneRefused, sameNext: Boolean): Int? = when {
    kind != LinkKind.USB || !refusal.explicit -> null
    sameNext && !refusal.notYetValid && !refusal.expired -> R.string.notif_replug_download
    else -> R.string.notif_replug
}
