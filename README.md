# Robot Operations Monitor — Base del examen final DAI

Proyecto adaptado de **Jornadas** (`android.zip`) con el mismo Gradle Wrapper, AGP, Kotlin, compilador Compose, SDK y conjunto de dependencias. Se reemplazó el caso de jornadas por supervisión de robots y se cambió el identificador de aplicación para no sobrescribir Jornadas en el dispositivo. Se configuró Release con minificación para mantener la concordancia con la defensa escrita.

## Abrir y ejecutar

1. Descomprimir en una carpeta nueva y abrir esta carpeta (`RobotOperationsMonitor`) en Android Studio.
2. Seleccionar JDK 17 en Gradle JDK. Android SDK 34 debe estar instalado.
3. Sincronizar Gradle y ejecutar `app` en el emulador/dispositivo. El Wrapper ya está incluido; no ejecutar scripts de instalación ni actualizar versiones.


| Componente | Versión conservada de Jornadas |
|---|---|
| Gradle | 8.7 |
| AGP | 8.5.2 |
| Kotlin y kapt | 1.9.24 |
| Compose Compiler | 1.5.14 |
| Compose BOM | 2024.06.00 |
| Lifecycle | 2.8.3 |
| Room | 2.6.1 |
| Retrofit y converter-gson | 2.11.0 |
| compileSdk / targetSdk | 34 / 34 |
| minSdk / JDK | 26 / 17 |

No se agregaron dependencias directas nuevas. OkHttp y Gson se utilizan a través de las dependencias transitivas ya presentes en Jornadas. Para el ViewModel se puede usar `by viewModels()` de Activity, como en el proyecto anterior.

## Fuentes de datos

- **Flota y operaciones:** cliente Retrofit con interceptor OkHttp local. `GET /robots` y `POST /robots/{id}/operations` producen JSON y errores reproducibles. La URL `https://robot-exam.invalid/` es nominal; nunca se abre una conexión real. No hay servidor ni robot físico. El archivo `mock_config.json` selecciona los escenarios para las próximas llamadas.
- **Directorio ficticio de operadores:** `GET https://jsonplaceholder.typicode.com/users/1`, consulta pública por HTTPS (443), sin token. Muestra nombre y usuario. No se envían datos de flota ni credenciales. El cliente público es independiente del interceptor local y tiene un timeout total configurado de 8 segundos. No es autenticación ni autorización.
- **GET alternativo local:** mismo contrato `OperatorApi`, respuesta local controlada a `/users/1`. Permite probar el caso sin Internet. El origen se muestra explícitamente al obtener una respuesta; no hay fallback automático que oculte un error real. Los contadores GET/POST de flota no incluyen las consultas de directorio.

El GET público es complementario; las cuatro consignas se pueden resolver íntegramente sin conexión después del build. Si la red del aula falla, configurar `operatorSource` en `MOCK`. Las dependencias deben estar cacheadas por separado de la conectividad en ejecución.

## Código inicial

`MainActivity.kt` concentra el estado y las consultas: esta deficiencia es deliberada. `local/RobotDatabase.kt` contiene la Entity, DAO y Database sin integración. `remote/` contiene interfaces y clientes Retrofit. `mock/` proporciona los escenarios de laboratorio, que no deben alterarse para simular resultados correctos. No existe panel de escenarios: se configura por JSON. La tarea se describe en `CONSIGNA.md`.

El estado crítico, el filtrado, la persistencia, el aislamiento de capas y las reglas de operación son trabajo del estudiante. No se proporciona una solución.

## Configurar el mock sin interfaz de pruebas

El archivo por defecto es `app/src/main/assets/mock_config.json`. Para cambiarlo en el código, editarlo y volver a ejecutar la app. No se requiere cambiar Kotlin ni Gradle. El mock lee la configuración en cada consulta; la copia privada `files/mock_config.json`, si existe, tiene prioridad sobre el asset. Esto permite modificar un escenario sin recompilar, reiniciar, rotar ni borrar Room.

```json
{
  "fetchMode": "NORMAL",
  "operationMode": "ACCEPTED",
  "operatorSource": "PUBLIC"
}
```

`fetchMode`: NORMAL, LOW_BATTERY, RECOVERED, THRESHOLD, WORKING, EMPTY, HTTP_ERROR, TIMEOUT, STALE o CUSTOM. `operationMode`: ACCEPTED, REJECTED, TIMEOUT. `operatorSource`: PUBLIC o MOCK. Los valores son sensibles a mayúsculas. En CUSTOM, `robots` es una lista de objetos con `id`, `name`, `sector`, `battery`, `status`, `ageSeconds`; ver `escenarios/custom.json`. `ageSeconds` es relativo al momento de la consulta, no un timestamp absoluto. Los datos inválidos producen un error, nunca se reemplazan silenciosamente por el escenario normal. Los presets conservan las flotas de los exámenes.

### Cambiar escenario en caliente (sin recompilar)

- **Windows (PowerShell):**
  ```powershell
  .\cambiar-mock.ps1 escenarios\threshold.json
  ```
- **Linux / macOS (Bash):**
  ```bash
  cat escenarios/threshold.json | adb shell "run-as ar.edu.dai.robotmonitor sh -c 'mkdir -p files && cat > files/mock_config.json'"
  ```
- **Volver a la configuración por defecto del asset (`app/src/main/assets/mock_config.json`):**
  ```bash
  adb shell "run-as ar.edu.dai.robotmonitor rm -f files/mock_config.json"
  ```

Luego pulsar **Actualizar** o **Consultar operador** en la aplicación.

## Compilación y ejecución por línea de comandos

```bash
# Compilar APK Debug
./gradlew assembleDebug

# Compilar APK Release (con R8 y Lint vital)
./gradlew assembleRelease

# Instalar en dispositivo/emulador conectado
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Arquitectura implementada

- `local/RobotDatabase.kt`: Room (`RobotEntity`, `RobotDao`, `RobotDatabase`) como fuente local observable, con `obtenerPorId` y `@Transaction reemplazarTodos` para reemplazo atómico de la flota.
- `data/RobotModels.kt`: Modelos de dominio (`Robot`, `RobotFilter`, resultados tipados) y `RobotRules` (regla de criticidad `ERROR || battery < 20` y validación simultánea de las 4 condiciones de solicitud con `updatedAt` en milisegundos epoch y límite exacto `<= 30_000 ms`).
- `data/RobotRepository.kt`: Coordina `RobotDao` y `ApiClient` (flota, operaciones y consulta auxiliar de operador), preservando el mock y su configuración externa sin tocar Room ante fallos de comunicación.
- `ui/RobotViewModel.kt`: Expone `StateFlow<RobotUiState>`, realiza carga inicial controlada en `init`, evita consultas simultáneas de flota, conserva filtro/búsqueda y resultados operativos en el ciclo de vida del ViewModel, actualiza la antigüedad cada 1 segundo mientras está suscripta la UI, reserva atómicamente solicitudes en curso y revalida contra Room antes de enviar cada `POST`.
- `ui/RobotScreen.kt` y `MainActivity.kt`: UI pura en Compose recolectando `uiState` con `collectAsStateWithLifecycle()`, sin acceso directo a Retrofit, Room ni `MockSettings`.

## Pruebas realizadas y resultados

Verificadas en emulador Android (`emulator-5554`) con compilación Debug y Release (`./gradlew assembleDebug` y `./gradlew assembleRelease` con R8 + Lint vital):

| Prueba / Escenario | Resultado observado |
|---|---|
| `normal.json` + envejecimiento | 1 único `GET /robots #1 mode=NORMAL`. Al superar 30s sin refrescar, R01 se bloqueó automáticamente con motivo `Telemetría desactualizada`. |
| `low_battery.json` → `recovered.json` con filtro `Críticos` activo | Con `Críticos (3)` seleccionado, al actualizar a `RECOVERED` sin cambiar el filtro, la lista pasó automáticamente a `Críticos (2)` (R01 y R02 visibles; R03 salió de críticos). |
| Rotación de pantalla con `Críticos` activo | El filtro `Críticos` se conservó seleccionado y no se ejecutó ningún nuevo `GET /robots`. |
| `threshold.json` y límites 19% / 20% | Batería 19% IDLE → crítico y bloqueado (`Batería 19% (requiere ≥ 20%)`). Batería 20% IDLE → no crítico y operación habilitada (`Críticos (1)`). |
| Límites de telemetría (≤ 30s vs > 30s) | Con muestra a 29s–30s la operación está habilitada; al superar 30s se bloquea automáticamente mostrando el motivo. |
| `working.json` | R01 en `WORKING` bloqueado con motivo `Estado WORKING (requiere IDLE)`. |
| `stale.json` | Telemetría de ~63s bloqueada con motivo `Telemetría desactualizada (63s > 30s)`. |
| `custom.json` | Carga correcta de la flota definida en JSON (`Todos (3)`, `Críticos (2)`). |
| `empty.json` | Muestra `Flota vacía confirmada (el servicio informó 0 robots).` y `Robots visibles: 0`. |
| `http_error.json` y `timeout.json` (Room vacío) | Muestran `Error sin datos almacenados` (HTTP 503 / timeout), diferenciados de flota vacía confirmada. |
| `http_error.json` y `timeout.json` (con datos + muerte de proceso) | Tras `am force-stop` y reapertura, Room conservó los 3 robots visibles y mostró `Error al actualizar ... Se muestran los últimos datos almacenados.` |
| Dos toques rápidos en R01 (mientras la 1.ª solicitud está en curso) | Confirmado en `logcat`: se ejecutó un único `POST /robots/R01/operations #1 mode=ACCEPTED`. |
| `operation_rejected.json` | Muestra `Rechazada explícitamente: Solicitud rechazada por el gateway`. |
| `operation_timeout.json` + rotación + recuperación + reinicio | Muestra `Resultado desconocido por falla de comunicación ... No se reenviará automáticamente.` Confirmado en `logcat` que no hubo reenvíos al rotar en curso, al recuperar comunicación (`normal.json`) ni al reiniciar. |
| Segundo plano | Al volver con el `ViewModel` vivo, el resultado operativo siguió visible. |
| Operador `MOCK` (`operator_mock.json`) y `PUBLIC` (`normal.json`) | `Mock local: Operador de laboratorio (demo)` y `HTTPS público: Leanne Graham (Bret)`. |
| Compilación Release con Lint y R8 | `./gradlew assembleRelease` (con `lintVitalRelease` y `minifyReleaseWithR8`) finalizado con `BUILD SUCCESSFUL`. |


