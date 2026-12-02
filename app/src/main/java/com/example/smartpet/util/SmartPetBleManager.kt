package com.example.smartpet.util

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.smartpet.repository.SmartPetRepository
import java.util.UUID

@SuppressLint("MissingPermission")
class SmartPetBleManager(
    private val context: Context,
    private val onStatusChanged: (String) -> Unit = {}
) {
    private val repository = SmartPetRepository()
    private val bluetoothAdapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private var bluetoothGatt: BluetoothGatt? = null
    private var targetCharacteristic: BluetoothGattCharacteristic? = null

    private val DEVICE_NAME = "SmartPet_ESP32"
    private val SERVICE_UUID = UUID.fromString("4fafc201-1fb5-459e-8fcc-c5c9c331914b")
    private val CHAR_UUID = UUID.fromString("beb5483e-36e1-4688-b7f5-ea07361b26a8")
    private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    fun startScanAndConnect() {
        val scanner = bluetoothAdapter?.bluetoothLeScanner
        if (scanner == null || bluetoothAdapter?.isEnabled == false) {
            onStatusChanged("Activa el Bluetooth del teléfono")
            return
        }
        onStatusChanged("Buscando $DEVICE_NAME...")
        scanner.startScan(scanCallback)
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (result.device.name == DEVICE_NAME) {
                bluetoothAdapter?.bluetoothLeScanner?.stopScan(this)
                onStatusChanged("Conectando a $DEVICE_NAME...")
                bluetoothGatt = result.device.connectGatt(context, false, gattCallback)
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                onStatusChanged("Conectado por BLE (Respaldo)")
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                onStatusChanged("Desconectado de BLE")
                targetCharacteristic = null
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val service = gatt.getService(SERVICE_UUID) ?: return
            val char = service.getCharacteristic(CHAR_UUID) ?: return
            targetCharacteristic = char

            gatt.setCharacteristicNotification(char, true)
            val descriptor = char.getDescriptor(CCCD_UUID)
            if (descriptor != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                } else {
                    @Suppress("DEPRECATION")
                    descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    gatt.writeDescriptor(descriptor)
                }
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            procesarYSubirDatos(String(value, Charsets.UTF_8))
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {
            @Suppress("DEPRECATION")
            val raw = characteristic.value ?: return
            procesarYSubirDatos(String(raw, Charsets.UTF_8))
        }
    }

    private fun procesarYSubirDatos(data: String) {
        try {
            val partes = data.trim().split(",")
            if (partes.size == 2) {
                val pesoGramos = partes[0].toDouble()
                val porcentaje = partes[1].toInt()

                val updateMap = mapOf(
                    "foodWeightGrams" to pesoGramos,
                    "foodPercent" to porcentaje,
                    "connectionMode" to "BLE",
                    "isDeviceOnline" to true,
                    "lastUpdated" to System.currentTimeMillis()
                )
                repository.updatePetData(updateMap)
                Log.d("SmartPetBLE", "Recibido por BLE -> $pesoGramos g ($porcentaje%)")
            }
        } catch (e: Exception) {
            Log.e("SmartPetBLE", "Error leyendo dato BLE: $data", e)
        }
    }

    fun sendCommand(comando: String) {
        val gatt = bluetoothGatt ?: return
        val char = targetCharacteristic ?: return
        val bytes = comando.toByteArray(Charsets.UTF_8)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gatt.writeCharacteristic(char, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            char.value = bytes
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(char)
        }
    }

    fun disconnect() {
        bluetoothGatt?.disconnect()
        bluetoothGatt?.close()
        bluetoothGatt = null
        targetCharacteristic = null
    }
}