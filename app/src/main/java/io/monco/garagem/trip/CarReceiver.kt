package io.monco.garagem.trip

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.IntentCompat
import io.monco.garagem.data.Store
import io.monco.garagem.rules.Notifier

/**
 * O telemóvel ligou-se (ou desligou-se) ao Bluetooth de algum aparelho.
 * Se for o carro escolhido nas definições, começa ou termina a viagem.
 */
class CarReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        val car = Store.settings.carAddress ?: return
        val device = IntentCompat.getParcelableExtra(
            intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java,
        ) ?: return
        val address = try {
            device.address
        } catch (_: SecurityException) {
            return
        }
        if (!address.equals(car, ignoreCase = true)) return

        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                Notifier.preTrip(context) // antes de arrancar: aviso imediato
                TripService.start(context)
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> TripService.requestStop()
        }
    }
}
