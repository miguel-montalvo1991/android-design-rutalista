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
- Capturar una foto con la cámara y procesarla directamente, o elegir una imagen de la galería, recortarla y procesarla con ML Kit Text Recognition en el teléfono. La app propone nombre, dirección, teléfono y notas para revisión antes de agregar los destinos.
- Buscar las direcciones reconocidas antes de agregarlas a la lista de destinos.
- Consultar en GitHub las publicaciones y los commits recientes del repositorio.
- Generar localmente un resumen de jornada y una recomendación basada en los datos disponibles de la ruta.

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
| ML Kit Text Recognition | Lectura local de notas de pedidos |
| Generación local | Resumen y recomendación de jornada, sin cuota ni llamadas a una IA externa |
| GitHub REST API | Lectura de releases y commits del repositorio |

### OpenRouteService

La aplicación consulta https://api.heigit.org/ para estos servicios:

| Operación | Ruta | Uso |
|---|---|---|
| Búsqueda de direcciones | GET /pelias/v1/search | Convierte texto en una dirección con coordenadas |
| Geocodificación inversa | GET /pelias/v1/reverse | Obtiene una dirección a partir de coordenadas |
| Cálculo de ruta | POST /openrouteservice/v2/directions/driving-car | Calcula recorrido, distancia, duración e instrucciones |
| Optimización | POST /vroom/v0/optimization | Propone un orden para las paradas |

### OCR local de pedidos

La importación de fotos usa ML Kit Text Recognition en el dispositivo. Las fotos tomadas con la cámara se leen directamente; las imágenes de la galería se pueden recortar antes de leerlas. Las fotos de cámara y los recortes se guardan temporalmente en la caché de la app. La imagen se procesa localmente. Para separar los campos con mayor precisión, usa etiquetas como Nombre:, Dirección: o Dirección de entrega:, Teléfono:, Celular: y Notas:. Separa cada bloque con un encabezado como Pedido 1, Ejemplo 1 o Entrega 1. El lector acepta etiquetas aunque el OCR omita los dos puntos y reconoce «ombre» cuando la cámara recorta la primera letra de «Nombre». Si encuentra etiquetas, ignora texto suelto de la interfaz; solo asigna Notas cuando aparece esa etiqueta y, en modo sin etiquetas, reconoce instrucciones breves como «Entregar en recepción». Si a un pedido le faltan nombre, dirección o teléfono, lo indica para que se revise antes de confirmar. Cuando no reconoce etiquetas, intenta inferir nombre, dirección y teléfono por el formato.

La geocodificación de las direcciones y el cálculo de rutas siguen dependiendo de OpenRouteService y de una conexión a internet. Si una dirección no se encuentra, el formulario conserva los datos para corregirla; al editar el pedido, se limpia el error anterior para que no se confunda con el resultado de la dirección corregida.

### Resumen de jornada

El resumen se genera localmente con el origen, las paradas, la distancia y la duración calculadas por ORS. No realiza llamadas a Gemini ni depende de una clave o cuota de IA.

### GitHub REST API

La app consulta estos recursos del repositorio público:

- GET /repos/miguel-montalvo1991/android-design-rutalista/releases?per_page=5
- GET /repos/miguel-montalvo1991/android-design-rutalista/commits?per_page=5

Esta integración **solo lee y muestra novedades**. No crea commits, no sube archivos ni actualiza el README. Los cambios de código se publican con Git desde Android Studio o una terminal. La consulta pública no requiere token.

## Configuración local

1. Obtén una clave de OpenRouteService.
2. Abre el archivo local.properties en la raíz del proyecto.
3. Agrega las propiedades, sin comillas:

    sdk.dir=RUTA_LOCAL_DEL_ANDROID_SDK
    ORS_API_KEY=tu_clave_ors

4. Sincroniza el proyecto con Gradle y compila la aplicación.

local.properties está excluido de Git. No compartas ni publiques sus valores. Gradle copia la clave de ORS a BuildConfig para usarla durante la ejecución. Por eso, aunque no se suba a Git, una clave incluida dentro del APK puede extraerse.

La búsqueda de direcciones, el cálculo de ruta y la optimización remota requieren conexión a internet y una clave válida de ORS. GitHub consulta el repositorio público sin token. La lectura de pedidos y el resumen de jornada se procesan localmente.

## Arquitectura

La aplicación utiliza MVVM con repositorios para separar la interfaz de las operaciones de datos.

- **Pantallas:** muestran el estado y reciben acciones del usuario.
- **RutaViewModel:** coordina búsquedas, importación, destinos, optimización y resumen.
- **RutaRepository:** consulta ORS y obtiene la ubicación del dispositivo.
- **IntegracionesRepository:** consulta las novedades de GitHub.
- **RutaViewModel:** genera el resumen de jornada local con las métricas de la ruta.
- **LocalOcrApi y PedidoOcrParser:** reconocen y separan el texto de las notas localmente.

## Estado de las pantallas

| Pantalla o función | Estado |
|---|---|
| Inicio: búsqueda, origen, destinos, mapa y GPS | Implementada |
| Importación de pedidos desde foto con OCR local | Implementada como diálogo en Inicio |
| Revisión: quitar, reemplazar y mover paradas | Implementada |
| Resumen: ruta, recomendación local y novedades GitHub | Implementada |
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
