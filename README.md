# PrestaAula

Aplicación Android para gestionar el préstamo de recursos del Centro de Recursos para el Aprendizaje (CRA) del Colegio Marcela Paz. Continuación del proyecto DSY1105 para la Evaluación Parcial 4.

**Integrantes** — Adonis Gomis y Diego Cid.

## Funcionalidades

| Perfil | Funciones |
| --- | --- |
| Docente | Consultar equipos por fecha y bloque, reservar, cancelar, confirmar retiro y devolución, y registrar disponibilidad horaria. |
| Encargado CRA | Crear, consultar, editar y eliminar equipos sin historial. Registrar retiros, devoluciones e incidencias. Consultar reportes. |
| Jefatura UTP y Administración | Consultar préstamos, historial de equipos y reportes de uso e incidencias. |

El servidor evita reservas simultáneas para el mismo equipo o docente en un bloque. 
Cuando se registra un retiro o una devolución, el préstamo y el inventario se guardan en la misma transacción. 
Una devolución con daños requiere observaciones y foto. 
Las devoluciones con daños o faltantes dejan el equipo en mantención.

## Arquitectura

- **Android** usa Kotlin, Jetpack Compose, Material 3, ViewModel, StateFlow y Retrofit. Mantiene la captura de fotos, las notificaciones y la navegación por perfil.
- **Usuarios** administra cuentas, sesiones y disponibilidad horaria. **Recursos** administra inventario, reservas y préstamos. Cada microservicio tiene su propia base H2 persistente. Recursos consulta a Usuarios para validar la sesión y el rol.
- **Room** conserva la última consulta de inventario y préstamos por cuenta. Las escrituras requieren comunicación con el servidor. La app actualiza la pantalla tras cada operación y consulta cambios de otros dispositivos cada cinco segundos mientras está abierta.
- **Feriados** consume Nager.Date con Retrofit y muestra los feriados nacionales de Chile en la fecha de reserva. Si la API externa falla, la consulta de disponibilidad y las reservas continúan operando.

## Ejecutar en Windows

1. Abre la carpeta `PrestaAula` en **Android Studio**. Usa un **JDK 17** y asegúrate de que el **Android SDK 35** esté instalado. El dispositivo o emulador requiere Android 8.0 o superior.
2. Desde PowerShell, en la carpeta del proyecto, compila los dos microservicios y ejecuta sus pruebas. Maven Wrapper descarga Maven la primera vez.

   ```powershell
   .\backend\mvnw.cmd -f backend\pom.xml clean verify
   ```

3. Desde la misma carpeta, abre dos terminales. Inicia Usuarios en la primera y Recursos en la segunda.

   ```powershell
   java -jar backend\usuarios\target\usuarios-1.0.0.jar
   ```

   ```powershell
   java -jar backend\recursos\target\recursos-1.0.0.jar
   ```

4. Con ambos servicios iniciados, ejecuta el módulo `app` en el emulador. También puedes instalar `entrega/PrestaAula-Parcial4.apk`. La configuración del emulador usa `10.0.2.2` para llegar al computador. [Red del emulador Android](https://developer.android.com/studio/run/emulator-networking-address)


### Celular físico por USB

Con la depuración USB habilitada y los dos servicios en ejecución, redirige los puertos con `adb` y genera el APK con las direcciones locales del celular.

```powershell
adb reverse tcp:8091 tcp:8091
adb reverse tcp:8092 tcp:8092
.\gradlew.bat :app:assembleRelease "-PusuariosUrl=http://127.0.0.1:8091/" "-PrecursosUrl=http://127.0.0.1:8092/"
adb install -r app\build\outputs\apk\release\app-release.apk
```

Si Android detecta una firma distinta a la de una versión anterior, usa un emulador limpio o ejecuta desde Android Studio con la misma firma de depuración que usabas antes. Room preserva las tablas de la versión anterior al actualizar con la misma firma. Los registros de esa instalación local siguen en el dispositivo. Los servicios inician con datos de demostración propios.

### Cuentas de demostración

| Perfil | Correo | Contraseña |
| --- | --- | --- |
| Docente | `docente@marcelapaz.cl` | `Docente123` |
| Docente 2 | `docente2@marcelapaz.cl` | `Docente123` |
| Encargado CRA | `cra@marcelapaz.cl` | `Cra12345` |
| Jefe UTP | `utp@marcelapaz.cl` | `Utp12345` |
| Jefe Administración | `admin@marcelapaz.cl` | `Admin12345` |

## Endpoints

Para las operaciones protegidas, la app envía `Authorization: Bearer <token>`. Las fechas de los préstamos se envían como `dateEpochDay`, el número de días desde el 1 de enero de 1970. El servidor calcula el día actual en la zona `America/Santiago`.

| Servicio | Método y ruta | Operación |
| --- | --- | --- |
| Usuarios · 8091 | `POST /api/auth/login` · `POST /api/auth/register` | Iniciar sesión o registrar a un docente. Ambos devuelven token y perfil. |
| Usuarios · 8091 | `GET /api/users/me` · `DELETE /api/auth/logout` | Validar sesión y revocar el token. |
| Usuarios · 8091 | `GET /api/availability` · `POST /api/availability` · `DELETE /api/availability/{id}` | Consultar, agregar y quitar bloques de disponibilidad del docente. |
| Recursos · 8092 | `GET /api/overview` | Consultar inventario, horarios ocupados y préstamos visibles para el perfil. |
| Recursos · 8092 | `POST /api/equipment` · `PUT /api/equipment/{id}` · `DELETE /api/equipment/{id}` | Crear, editar y eliminar un equipo sin historial. |
| Recursos · 8092 | `GET /api/loans/slot?equipmentId=…&date=…&block=…` | Consultar un bloque para reservar. |
| Recursos · 8092 | `POST /api/loans` · `PATCH /api/loans/{id}/pickup` · `DELETE /api/loans/{id}` | Reservar, registrar retiro y cancelar una reserva. |
| Recursos · 8092 | `POST /api/loans/{id}/return` · `GET /api/loans/{id}/photo` | Registrar una devolución y subir o consultar la foto. La carga usa `multipart/form-data` con `condition`, `observations` y `photo`. |
| Nager.Date · HTTPS | `GET https://date.nager.at/api/v3/PublicHolidays/{year}/CL` | Consultar los feriados chilenos del año seleccionado. |

## Pruebas y demostración

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:logicCoverage
```

El informe de JaCoCo queda en `app/build/reports/jacoco/logicCoverage/html/index.html`. La medición cubre los ViewModels, repositorios, validaciones, modelos y manejo de sesión, fechas y errores HTTP. Las pruebas de los microservicios se ejecutan con el comando Maven de la sección anterior.

En esta entrega pasaron **27 pruebas unitarias de Android**. 

1. Como docente, elige un equipo libre. En el formulario muestra el feriado para una fecha disponible y vuelve a hoy para reservar un bloque.
2. Con Docente 2, consulta ese equipo y el mismo bloque. Debe aparecer ocupado. Si intentas reservarlo, el servidor devuelve un conflicto.
3. Como CRA, registra el retiro y una devolución con daños. Agrega observaciones y una foto. El equipo debe quedar en mantención.
4. Como UTP, consulta la incidencia en Reportes y abre el préstamo para ver la foto.
5. Como CRA, crea, edita y elimina un equipo de prueba sin historial para comprobar el CRUD de inventario.

## APK y firma

El APK de entrega y el JKS están en `entrega/`. La firma académica está configurada en `app/build.gradle.kts`. Se reproduce con `.\gradlew.bat :app:assembleRelease`. La clave de demostración usa el alias `prestaaula-entrega` y la contraseña `PrestaAulaDemo26`. Su uso es para esta entrega académica. Para otra clave JKS, la configuración acepta `PRESTAAULA_KEYSTORE`, `PRESTAAULA_STORE_PASSWORD`, `PRESTAAULA_KEY_ALIAS` y `PRESTAAULA_KEY_PASSWORD`. [Firma de apps Android](https://developer.android.com/studio/publish/app-signing)

![Verificación del APK y el archivo JKS](entrega/verificacion-firma.png)

## Trabajo en equipo

La [planificación para GitHub y Trello](docs/PLAN_TRELLO_Y_COMMITS.md) indica cómo distribuir y evidenciar el trabajo. Completen el segundo integrante y número de equipo, los enlaces al repositorio y tablero, y la captura del tablero con actividad real antes de entregar.
