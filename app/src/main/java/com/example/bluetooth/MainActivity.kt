package com.example.bluetooth

import android.Manifest
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.*
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet

class MainActivity : AppCompatActivity() {

    private val UUID_SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private var btSocket: BluetoothSocket? = null
    private var outputStream: OutputStream? = null
    private var inputStream: InputStream? = null
    private var dispositivoSeleccionado: BluetoothDevice? = null
    private var leyendoDatos = false // controla el hilo de lectura

    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var tvDispositivo: TextView
    private lateinit var tvTemperatura: TextView
    private lateinit var tvUltimaLectura: TextView
    private lateinit var lineChart: LineChart
    private val tempEntries = ArrayList<Entry>()
    private var contadorLecturas = 0f
    private val MAX_PUNTOS = 20
    private lateinit var btnConectar: Button
    private lateinit var btnSeleccionar: Button
    private lateinit var btnPin2: Button
    private lateinit var btnPin4: Button
    private lateinit var btnPin32: Button

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus        = findViewById(R.id.tvStatus)
        tvLog           = findViewById(R.id.tvLog)
        tvDispositivo   = findViewById(R.id.tvDispositivo)
        tvTemperatura   = findViewById(R.id.tvTemperatura)
        tvUltimaLectura = findViewById(R.id.tvUltimaLectura)
        lineChart       = findViewById(R.id.lineChart)  // ← Nueva
        configurarGrafica()                              // ← Nueva
        btnConectar     = findViewById(R.id.btnConectar)
        btnSeleccionar  = findViewById(R.id.btnSeleccionar)
        btnPin2         = findViewById(R.id.btnPin2)
        btnPin4         = findViewById(R.id.btnPin4)
        btnPin32        = findViewById(R.id.btnPin32)

        btnSeleccionar.setOnClickListener { mostrarListaDispositivos() }
        btnConectar.setOnClickListener   { conectar() }

        configurarToggle(btnPin2,  "PIN2_ON",  "PIN2_OFF")
        configurarToggle(btnPin4,  "PIN4_ON",  "PIN4_OFF")
        configurarToggle(btnPin32, "PIN32_ON", "PIN32_OFF")
    }

    private fun configurarGrafica() {
        lineChart.apply {
            description.isEnabled = false
            setTouchEnabled(true)
            isDragEnabled = true
            setScaleEnabled(false)
            setPinchZoom(false)
            setDrawGridBackground(false)
            legend.isEnabled = false

            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                setDrawGridLines(false)
                granularity = 1f
                textColor = Color.parseColor("#888888")
            }

            axisLeft.apply {
                setDrawGridLines(true)
                gridColor = Color.parseColor("#EEEEEE")
                textColor = Color.parseColor("#888888")
                axisMinimum = 0f
                axisMaximum = 50f
            }

            axisRight.isEnabled = false
        }
    }

    private fun configurarToggle(btn: Button, cmdOn: String, cmdOff: String) {
        btn.setOnClickListener {
            if (btn.text.toString() == "ON") {
                btn.text = "OFF"
                btn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#F44336"))
                enviar(cmdOff)
            } else {
                btn.text = "ON"
                btn.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#4CAF50"))
                enviar(cmdOn)
            }
        }
    }

    private fun mostrarListaDispositivos() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ActivityCompat.checkSelfPermission(this,
                    Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this,
                    arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 1)
                return
            }
        }

        val btAdapter = BluetoothAdapter.getDefaultAdapter()
        val dispositivos = btAdapter.bondedDevices.toList()

        if (dispositivos.isEmpty()) {
            log("⚠️ No hay dispositivos vinculados")
            return
        }

        val nombres = dispositivos.map { it.name ?: "Sin nombre" }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("Selecciona tu ESP32")
            .setItems(nombres) { _, index ->
                dispositivoSeleccionado = dispositivos[index]
                tvDispositivo.text = "Dispositivo: ${dispositivos[index].name}"
                log("📱 Seleccionado: ${dispositivos[index].name}")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun conectar() {
        if (dispositivoSeleccionado == null) {
            log("⚠️ Primero selecciona un dispositivo")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val permisoConnect = ActivityCompat.checkSelfPermission(this,
                Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
            val permisoScan = ActivityCompat.checkSelfPermission(this,
                Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED

            if (permisoConnect || permisoScan) {
                ActivityCompat.requestPermissions(this,
                    arrayOf(
                        Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.BLUETOOTH_SCAN
                    ), 1)
                return
            }
        }

        leyendoDatos = false
        try { btSocket?.close() } catch (e: IOException) {}

        Thread {
            var conectado = false

            // Intento 1: Método estándar UUID
            try {
                log("🔄 Intentando conexión estándar...")
                btSocket = dispositivoSeleccionado!!
                    .createRfcommSocketToServiceRecord(UUID_SPP)
                btSocket!!.connect()
                conectado = true
            } catch (e: Exception) {
                runOnUiThread { log("🔄 Intentando método alternativo...") }
                try { btSocket?.close() } catch (e2: Exception) {}
            }

            // Intento 2: Método por reflexión si falló el primero
            if (!conectado) {
                try {
                    val metodo = dispositivoSeleccionado!!.javaClass.getMethod(
                        "createRfcommSocket", Int::class.java
                    )
                    btSocket = metodo.invoke(dispositivoSeleccionado!!, 1) as BluetoothSocket
                    btSocket!!.connect()
                    conectado = true
                } catch (e: Exception) {
                    runOnUiThread {
                        tvStatus.text = "● Desconectado"
                        tvStatus.setTextColor(0xFFF44336.toInt())
                        log("❌ Error: ${e.message}")
                    }
                    try { btSocket?.close() } catch (e2: Exception) {}
                }
            }

            if (conectado) {
                outputStream = btSocket!!.outputStream
                inputStream  = btSocket!!.inputStream

                runOnUiThread {
                    tvStatus.text = "● Conectado"
                    tvStatus.setTextColor(0xFF4CAF50.toInt())
                    log("✅ Conectado a ${dispositivoSeleccionado!!.name}")
                }
                iniciarLectura()
            }
        }.start()
    }

    // 🌡️ Hilo que escucha datos del ESP32 continuamente
    private fun iniciarLectura() {
        leyendoDatos = true
        Thread {
            val buffer = StringBuilder()
            val byteArray = ByteArray(1024)

            while (leyendoDatos) {
                try {
                    val bytes = inputStream!!.read(byteArray)
                    val chunk = String(byteArray, 0, bytes)
                    buffer.append(chunk)

                    // Procesar líneas completas (terminadas en \n)
                    while (buffer.contains('\n')) {
                        val lineaCompleta = buffer.substring(0, buffer.indexOf('\n')).trim()
                        buffer.delete(0, buffer.indexOf('\n') + 1)

                        if (lineaCompleta.isNotEmpty()) {
                            procesarDato(lineaCompleta)
                        }
                    }
                } catch (e: IOException) {
                    leyendoDatos = false
                    handler.post {
                        tvStatus.text = "● Desconectado"
                        tvStatus.setTextColor(0xFFF44336.toInt())
                        log("❌ Conexión perdida")
                    }
                }
            }
        }.start()
    }

    // 🔍 Procesa el dato recibido del ESP32
    private fun procesarDato(dato: String) {
        if (dato.startsWith("TEMP:")) {
            val valor = dato.removePrefix("TEMP:").trim()
            val hora  = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
            val temp  = valor.toFloatOrNull() ?: return

            handler.post {
                // Actualizar texto
                tvTemperatura.text   = "$valor °C"
                tvUltimaLectura.text = "Última lectura: $hora"

                // Color según temperatura
                val color = when {
                    temp >= 35f -> Color.parseColor("#F44336")
                    temp >= 25f -> Color.parseColor("#FF9800")
                    else        -> Color.parseColor("#2196F3")
                }
                tvTemperatura.setTextColor(color)

                // ── Actualizar gráfica ──
                tempEntries.add(Entry(contadorLecturas++, temp))
                if (tempEntries.size > MAX_PUNTOS) tempEntries.removeAt(0)

                val dataSet = LineDataSet(tempEntries, "Temperatura").apply {
                    this.color     = color
                    lineWidth      = 2f
                    circleRadius   = 4f
                    setCircleColor(color)
                    setDrawValues(true)
                    valueTextSize  = 9f
                    valueTextColor = Color.parseColor("#555555")
                    mode           = LineDataSet.Mode.CUBIC_BEZIER
                    setDrawFilled(true)
                    fillColor      = color
                    fillAlpha      = 30
                }

                lineChart.data = LineData(dataSet)
                lineChart.notifyDataSetChanged()
                lineChart.invalidate()
            }
        } else {
            handler.post { log("📩 ESP32: $dato") }
        }
    }

    private fun enviar(comando: String) {
        if (outputStream == null) {
            log("⚠️ No conectado")
            return
        }
        Thread {
            try {
                outputStream!!.write(comando.toByteArray())
                runOnUiThread { log("📤 Enviado: ${comando.trim()}") }
            } catch (e: IOException) {
                runOnUiThread { log("❌ Error al enviar") }
            }
        }.start()
    }

    private fun log(msg: String) {
        tvLog.text = "Log: $msg"
    }

    override fun onDestroy() {
        super.onDestroy()
        leyendoDatos = false
        try { btSocket?.close() } catch (e: IOException) {}
    }
}