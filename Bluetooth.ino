#include "BluetoothSerial.h"

BluetoothSerial SerialBT;

#define PIN_LM35 34
#define Ventilador 2
#define motor_agua 4
#define Foco 32
#define Chip_enable1 23
#define Chip_enable2 22

void setup() {
  Serial.begin(115200);
  pinMode(Ventilador, OUTPUT);
  pinMode(motor_agua, OUTPUT);
  pinMode(Foco, OUTPUT);
  pinMode(PIN_LM35, INPUT);
  pinMode(Chip_enable1, OUTPUT);
  pinMode(Chip_enable2, OUTPUT);

  //Ventilador
  digitalWrite(Ventilador, LOW); //Pin que controla ventilador
  digitalWrite(Chip_enable1, HIGH); //Chip enable

  //Foco
  digitalWrite(Foco, LOW);

  //Motor de agua
  digitalWrite(Chip_enable2, HIGH);
  digitalWrite(motor_agua, HIGH);

  SerialBT.begin("ESP32-Test"); // Mismo nombre que en la app
  Serial.println("✅ Bluetooth listo");
}

void loop() {
  if (SerialBT.available()) {
    String cmd = SerialBT.readStringUntil('\n');
    cmd.trim();
    Serial.println("Recibido: " + cmd);

    if      (cmd == "PIN2_ON")  digitalWrite(Ventilador, HIGH);
    else if (cmd == "PIN2_OFF") digitalWrite(Ventilador, LOW);
    else if (cmd == "PIN4_OFF")  digitalWrite(motor_agua, HIGH);
    else if (cmd == "PIN4_ON") digitalWrite(motor_agua, LOW);
    else if (cmd == "PIN32_ON") digitalWrite(Foco, HIGH);
    else if (cmd == "PIN32_OFF") digitalWrite(Foco, LOW);
  }

  static unsigned long ultimoEnvio = 0;
  if (millis() - ultimoEnvio >= 2000) {
    float temp = leerTemperatura();
    SerialBT.println("TEMP:" + String(temp, 1));
    Serial.println("TEMP:" + String(temp, 1));
    ultimoEnvio = millis();
  }

}

float leerTemperatura() {
  // Promedio de 10 lecturas para mayor estabilidad
  int suma = 0;
  for (int i = 0; i < 10; i++) {
    suma += analogRead(PIN_LM35);
    delay(5);
  }
  float promedio = suma / 10.0;

  // Conversión: voltaje → temperatura
  // LM35: 10mV por °C
  // ESP32 ADC: 3.3V referencia, 12 bits (4095)
  float voltaje = (promedio / 4095.0) * 3.3;
  float temperatura = voltaje * 100.0; // 10mV/°C → *100

  return temperatura;
}
