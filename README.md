# NoDistra — Enfoque y Control de Tiempo en Android

**NoDistra** es una aplicación nativa para Android desarrollada en **Kotlin** y **Jetpack Compose (Material 3)** orientada a reducir la procrastinación y recuperar el tiempo de concentración. A través de límites diarios estrictos y horarios de descanso programados, la aplicación restringe el acceso a aplicaciones distractoras con una interfaz sobria, minimalista y 100 % privada.

---

## Características Principales

* **Bloqueo Estricto en Primer Plano:** Superposición nativa (`AccessibilityService` + `WindowManager`) que intercepta y bloquea al instante las aplicaciones restringidas al alcanzar el límite configurado o entrar en horario de descanso.
* **Límite Diario de Uso:** Monitoreo continuo del tiempo en pantalla mediante `UsageStatsManager` con reinicio automático diario.
* **Modo Sueño Programable:** Bloqueo automático durante la ventana de descanso nocturno configurada por el usuario (con soporte para horarios que cruzan la medianoche).
* **Reportes y Métricas:** Visualización clara del tiempo consumido en el día actual (`Dashboard`) y comparativa de hábitos semanales (`Weekly Report`).
* **Privacidad Local por Diseño:** Toda la configuración, reglas y registros de actividad permanecen almacenados exclusivamente en el dispositivo sin depender de servidores externos ni cuentas en la nube.

---

## Stack Tecnológico y Arquitectura

El proyecto sigue los principios de **Clean Architecture** y el patrón **MVVM** con flujo de datos reactivo:

* **Lenguaje:** Kotlin
* **Interfaz de Usuario:** Jetpack Compose + Material 3 (Tema oscuro personalizado en tonos pizarra, azul marino y verde bosque mate)
* **Arquitectura y Concurrencia:** ViewModel, StateFlow, Kotlin Coroutines y Navigation Compose
* **Persistencia Local:** Room Database y Preferences DataStore
* **Servicios y Procesos en Segundo Plano:**
  * `AccessibilityService` para la detección de paquetes activos y renderizado del escudo de bloqueo.
  * `UsageStatsManager` para la consulta precisa de estadísticas de uso del sistema.
  * `WorkManager` para la evaluación periódica de reglas, notificaciones y reinicios diarios.

---

## Estructura del Proyecto

```text
app/src/main/java/com/example/nodistra/
├── data/            # Implementaciones de Room, DataStore y acceso a UsageStatsManager
├── domain/          # Modelos de dominio, reglas de negocio (BlockEngine) y utilidades de tiempo (BlockTime)
├── presentation/    # Pantallas en Jetpack Compose, ViewModels, navegación y tema visual
├── service/         # Servicio de Accesibilidad (AppBlockerAccessibilityService) y WorkManager
└── MainActivity.kt  # Punto de entrada y gestión del ciclo de vida de la UI
```

---

## Requisitos y Compilación

1. **Android Studio:** Versión Ladybug o superior recomendada.
2. **SDK de Android:**
   * `minSdk`: 24 (Android 7.0)
   * `targetSdk` / `compileSdk`: 37
   * `Java`: Versión 11 (con *Core Library Desugaring* habilitado para `java.time`).
3. **Instalación:**
   ```bash
   git clone https://github.com/Trem28/NoDistra-Android.git
   ```
   Abre el proyecto en Android Studio, sincroniza Gradle y ejecuta la aplicación en un dispositivo físico o emulador.

---

## Permisos Requeridos en el Dispositivo

Para operar correctamente, la aplicación solicita explícitamente al usuario los siguientes permisos del sistema durante la configuración inicial:

* **Acceso a Datos de Uso (`PACKAGE_USAGE_STATS`):** Necesario para calcular los minutos diarios acumulados por aplicación.
* **Servicio de Accesibilidad (`BIND_ACCESSIBILITY_SERVICE`):** Indispensable para detectar cuándo se abre una aplicación limitada y mostrar la pantalla de bloqueo.
* **Notificaciones (`POST_NOTIFICATIONS`):** Para alertar al usuario antes de alcanzar el límite diario o iniciar el modo descanso.

---

## Licencia

Proyecto desarrollado por **Trem28**.