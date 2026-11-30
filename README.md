# RutaLista

Aplicación Android para ayudar a domiciliarios independientes del Área Metropolitana del Valle de Aburrá a organizar y calcular sus recorridos de entrega.

**Programa:** Análisis y Desarrollo de Software (ADSO), SENA
**Plataforma:** Android
**Lenguaje:** Kotlin

## Problema y objetivo

Los pedidos pueden llegar por mensajes o notas y sus direcciones deben organizarse manualmente. RutaLista reúne el origen y los destinos, permite revisar el orden de las paradas y calcula el recorrido.

## Funcionalidades implementadas

- Buscar direcciones por texto y seleccionar ubicaciones desde el mapa.
- Usar el GPS del dispositivo para definir el origen.
- Agregar, quitar, reemplazar y reordenar destinos.
- Calcular una ruta en automóvil con distancia y duración estimadas.
- Optimizar el orden de las paradas con VROOM mediante OpenRouteService. Si esa optimización falla, la app aplica un orden local por proximidad en línea recta. El cálculo de la ruta por carretera sigue dependiendo de ORS.
- Importar una foto de una nota de pedidos con Gemini. Extrae nombre, dirección, teléfono y notas; la persona puede revisar y corregir los campos.
- Buscar las direcciones reconocidas antes de agregarlas a la lista de destinos.
- Consultar en GitHub las publicaciones y los commits recientes del repositorio.
- Solicitar a Gemini un resumen de jornada y dos recomendaciones basadas en los datos disponibles de la ruta.

## Flujo principal

1. Definir el origen con búsqueda, mapa o GPS.
2. Agregar destinos manualmente o importar una foto de pedidos.
3. Revisar los pedidos extraídos y corregirlos si es necesario.
4. Optimizar el orden de las paradas y calcular la ruta.
5. Revisar la lista y abrir el resumen de jornada.

## Herramientas y servicios

| Herramienta | Uso en RutaLista |
|---|---|
| Kotlin | Lenguaje de la aplicación |
| Jetpack Compose y Material 3 | Interfaz de usuario |
| MVVM y Repository | Separación de interfaz, estado y acceso a datos |
| Retrofit, Gson y OkHttp | Comunicación con servicios HTTP |
| osmdroid y OpenStreetMap | Visualización y selección de ubicaciones en el mapa |
| Google Play Services Location | Ubicación GPS |
| OpenRouteService (ORS) | Geocodificación, cálculo de rutas y optimización de paradas |
| Gemini API | Extracción de pedidos desde imágenes y recomendaciones de jornada |
| GitHub REST API | Lectura de releases y commits del repositorio |

### OpenRouteService

La aplicación consulta https://api.heigit.org/ para estos servicios:

| Operación | Ruta | Uso |
|---|---|---|
| Búsqueda de direcciones | GET /pelias/v1/search | Convierte texto en una dirección con coordenadas |
| Geocodificación inversa | GET /pelias/v1/reverse | Obtiene una dirección a partir de coordenadas |
| Cálculo de ruta | POST /openrouteservice/v2/directions/driving-car | Calcula recorrido, distancia, duración e instrucciones |
| Optimización | POST /vroom/v0/optimization | Propone un orden para las paradas |

### Gemini

La app realiza dos solicitudes distintas a Gemini:

| Función | Modelo usado en el código | Resultado |
|---|---|---|
| Leer una foto de pedidos | gemini-3.8-flash | Datos estructurados: nombre, dirección, teléfono y notas |
| Recomendar sobre la jornada | gemini-3.5-flash-lite | Resumen y recomendaciones basados en origen, destinos y métricas conocidas |

La app no usa Gemini para calcular distancia, duración o tráfico. Esas métricas vienen de ORS. Los pedidos reconocidos se muestran para revisión y sus direcciones se geocodifican antes de agregarse a la ruta. Ante respuestas HTTP 503, la importación reintenta automáticamente hasta dos veces y conserva la foto para permitir otro intento. Ante el límite HTTP 429, indica que se debe esperar a que haya cuota disponible.

### GitHub REST API

La app consulta estos recursos del repositorio público:

- GET /repos/miguel-montalvo1991/android-design-rutalista/releases?per_page=5
- GET /repos/miguel-montalvo1991/android-design-rutalista/commits?per_page=5

Esta integración **solo lee y muestra novedades**. No crea commits, no sube archivos ni actualiza el README. Los cambios de código se publican con Git desde Android Studio o una terminal. La consulta pública no requiere token.

## Configuración local

1. Obtén las claves de OpenRouteService y Gemini.
2. Abre el archivo local.properties en la raíz del proyecto.
3. Agrega las propiedades, sin comillas:

    sdk.dir=RUTA_LOCAL_DEL_ANDROID_SDK
    ORS_API_KEY=tu_clave_ors
    GEMINI_API_KEY=tu_clave_gemini

4. Sincroniza el proyecto con Gradle y compila la aplicación.

local.properties está excluido de Git. No compartas ni publiques sus valores. Gradle copia las claves de ORS y Gemini a BuildConfig para usarlas durante la ejecución. Por eso, aunque no se suban a Git, una clave incluida dentro del APK puede extraerse. La integración directa de Gemini sirve para pruebas académicas; para distribuir la aplicación, se recomienda llamar a Gemini desde un backend que proteja la clave.

La búsqueda de direcciones, el cálculo de ruta, la optimización remota y las funciones de Gemini requieren conexión a internet y claves válidas. GitHub consulta el repositorio público sin token.

## Arquitectura

La aplicación utiliza MVVM con repositorios para separar la interfaz de las operaciones de datos.

- **Pantallas:** muestran el estado y reciben acciones del usuario.
- **RutaViewModel:** coordina búsquedas, importación, destinos, optimización y resumen.
- **RutaRepository:** consulta ORS y obtiene la ubicación del dispositivo.
- **IntegracionesRepository:** consulta las novedades de GitHub y genera recomendaciones de jornada con Gemini.
- **GeminiApi:** analiza imágenes de notas y extrae datos de pedidos.

## Estado de las pantallas

| Pantalla o función | Estado |
|---|---|
| Inicio: búsqueda, origen, destinos, mapa y GPS | Implementada |
| Importación de pedidos desde foto | Implementada como diálogo en Inicio |
| Revisión: quitar, reemplazar y mover paradas | Implementada |
| Resumen: ruta, recomendaciones Gemini y novedades GitHub | Implementada |
| Planificación y Siguiente entrega | Marcadores pendientes de implementación |

El orden sugerido por la alternativa local usa proximidad geográfica en línea recta. No representa necesariamente la ruta más rápida por carretera.

## Enlaces del proyecto

| Recurso | Enlace |
|---|---|
| Repositorio | [android-design-rutalista](https://github.com/miguel-montalvo1991/android-design-rutalista) |
| Prototipo UI/UX en Google Stitch | [Abrir prototipo](https://stitch.google.com/projects/10905825141307537811) |
| Video de presentación | Pendiente de agregar |

## Integrantes

- Luis Miguel Montalvo
- Diego Bermúdez

---

Proyecto académico del programa ADSO, SENA. Usa datos de prueba y no publiques claves de API.
