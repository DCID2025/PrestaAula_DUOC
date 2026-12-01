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
