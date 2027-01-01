KinAttic puede conectarse por sí mismo a un **reloj Xiaomi**, como el **Xiaomi Watch S5**, sin que la app Mi Fitness
esté abierta. Obtienes **frecuencia cardiaca en vivo en cada entrenamiento**, además de pasos, frecuencia cardiaca,
sueño, estrés, oxígeno en sangre, frecuencia cardiaca en reposo y los entrenamientos del reloj con sus rutas GPS.

Este complemento se hizo a partir del proyecto de código abierto Gadgetbridge y **todavía no se probó en un reloj
real**. Si algo no funciona, envía el **registro de conexión** (ver abajo).

## Antes de vincular: la clave de autenticación

Un reloj Xiaomi solo habla con una app que conoce su **clave de autenticación**, un secreto de 32 letras y números. La
app Mi Fitness la crea cuando vincula el reloj.

1. Vincula el reloj una vez con la app **Mi Fitness** y una cuenta Xiaomi, como indica la caja del reloj.
2. Obtén la clave. Dos formas que no requieren cambiar nada en el teléfono, ambas con una computadora:
   - **El registro de Mi Fitness.** Conecta el teléfono a la computadora con un cable y abre la carpeta
     **Android/data/com.mi.health/files/log** (en algunos teléfonos **com.xiaomi.wearable** en lugar de com.mi.health).
     Abre el archivo de registro más reciente con un editor de texto y busca `encryptKey` o `authKey`. La clave son las
     32 letras y números que siguen; si hay varias, usa la última.
   - **Xiaomi Cloud Tokens Extractor**, una herramienta gratuita (github.com/PiotrMachowski/Xiaomi-cloud-tokens-extractor).
     Inicias sesión con tu cuenta Xiaomi y te muestra tus dispositivos con sus claves.

   La página de Gadgetbridge **gadgetbridge.org/basics/pairing/huami-xiaomi-server** describe ambas, y una tercera para
   teléfonos con acceso root.
3. **No quites nunca el reloj de Mi Fitness** después, y no lo restablezcas: ambas cosas crean una clave nueva, y
   KinAttic necesita la nueva.

## Vincular

1. El reloj habla con una sola app a la vez. En el teléfono, quítale a Mi Fitness el permiso de **Dispositivos
   cercanos** (Ajustes de Android › Apps › Mi Fitness › Permisos), o desinstala Mi Fitness. Deja el reloj vinculado en
   los **ajustes de Bluetooth** del teléfono: KinAttic usa esa vinculación.
2. Abre la página de este complemento y toca **Buscar** con el reloj junto al teléfono. El reloj aparece en la lista
   como "Xiaomi Watch S5" con su tamaño.
3. Toca tu reloj y escribe la clave de autenticación. Puede empezar con `0x`; los espacios no importan.
4. Si el reloj rechaza la clave, vuelve a obtenerla (paso 2 de arriba), toca **Olvidar** en la página del complemento y
   vincúlalo otra vez.

La primera sincronización copia todo lo que el reloj todavía tiene, y puede tardar unos minutos. Después, KinAttic
sincroniza al conectarse, después de cada entrenamiento y con **Sincronizar ahora**. Como en Gadgetbridge, el reloj
borra lo que se copió, así que Mi Fitness ya no lo recibe. Si todavía usas Mi Fitness de vez en cuando, activa **Dejar
los datos en el reloj** en los ajustes del complemento.

## Notificaciones del teléfono

KinAttic puede mostrar las notificaciones del teléfono en el reloj: mensajes (WhatsApp y otros), correos y llamadas.

1. En la página del reloj en KinAttic, activa **Mostrar notificaciones del teléfono** en la tarjeta **Notificaciones del teléfono**.
2. Toca **Permitir acceso a las notificaciones** y activa KinAttic en la lista de Android. Si Android dice que el ajuste está restringido (lo hace con las apps instaladas desde un archivo), abre Ajustes de Android › Apps › KinAttic, toca ⋮ arriba a la derecha, elige **Permitir ajustes restringidos** y vuelve a intentarlo.
3. Las apps aparecen en la tarjeta después de su primera notificación. Toca las que quieras; con **Todo**, le llegan las notificaciones de todas las apps.

Mientras esto está activo, el reloj sigue conectado, también con KinAttic cerrada, para que las notificaciones lleguen enseguida. Lo que silenciaste en el teléfono sigue en silencio. Una llamada suena en el reloj hasta que la contestas o termina. Contestar, rechazar o responder desde el reloj aún no funciona. Las notificaciones aún no se probaron en un reloj real.

## Bueno saber

- **Bluetooth clásico.** A diferencia de la mayoría de pulseras y relojes, el Watch S5 se conecta por Bluetooth clásico.
  Los complementos pueden usarlo desde la versión 14 de la API de complementos, así que este complemento necesita la
  versión más nueva de KinAttic.
- **La frecuencia cardiaca en vivo** cuenta como la de una banda de pecho: se guarda con el entrenamiento y se usa para
  zonas y calorías. Si también usas una banda, cuenta la banda y el reloj completa cuando ella se corta.
- **Los entrenamientos grabados en el reloj**, también sin el teléfono, llegan con la siguiente sincronización: deporte,
  hora, distancia, pasos, calorías, frecuencia cardiaca promedio y máxima, y la ruta GPS. La frecuencia cardiaca segundo
  a segundo de un entrenamiento todavía no se lee; la de cada minuto del día sí.
- **El fútbol** y otros deportes que no tienen equivalente en KinAttic llegan como un entrenamiento con su nombre, como
  Fútbol o Futsal.
- **El sueño** llega con sueño ligero, profundo y REM tal como el reloj lo calculó.
- **Las actualizaciones de firmware** siguen llegando por Mi Fitness. Vuelve a permitir la app para una actualización,
  sin quitar el reloj de ahí, y luego quítale el permiso otra vez.
- El clima y las esferas no se envían al reloj.
- **Copiar registro de la conexión**, al final de la página, ayuda a averiguar por qué algo no funciona.

El código de conexión viene del proyecto de código abierto Gadgetbridge (AGPL-3.0).
