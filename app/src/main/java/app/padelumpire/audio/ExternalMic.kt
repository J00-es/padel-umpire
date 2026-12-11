package app.padelumpire.audio

import android.media.AudioDeviceInfo
import android.media.AudioManager

/**
 * Plugged-in microphones: a DJI Mic (or Rode, Hollyland, Boya…) receiver in the USB-C port, a USB mic,
 * or a wired headset mic. Android normally records from these instead of the phone's own mic; this also
 * tells the app which one it is so the status line can show it, and keeps the umpire on the phone speaker.
 */
object ExternalMic {
    /** Higher is preferred; 0 = not an external mic. */
    fun rank(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE -> 4      // most clip-on receivers (DJI Mic, Mic 2, Mic Mini)
        AudioDeviceInfo.TYPE_USB_HEADSET -> 3
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> 2
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> 1   // 3.5 mm receivers via an adapter
        else -> 0
    }

    fun find(am: AudioManager): AudioDeviceInfo? =
        am.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { rank(it.type) > 0 }.maxByOrNull { rank(it.type) }

    fun label(d: AudioDeviceInfo): String {
        val name = d.productName?.toString()?.trim().orEmpty().ifEmpty { "External mic" }
        val kind = when (d.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired"
            else -> "USB"
        }
        return "$name ($kind)"
    }

    fun phoneSpeaker(am: AudioManager): AudioDeviceInfo? =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

    /** True when a plugged-in device could also take the sound away from the phone speaker. */
    fun hasExternalOutput(am: AudioManager): Boolean =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { rank(it.type) > 0 || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES }
}
