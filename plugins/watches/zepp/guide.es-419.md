KinAttic puede conectarse por sí solo a un **reloj Amazfit con Zepp OS**, como el **Active Max** o el **Balance 2**, sin que la app Zepp
esté funcionando. Obtienes **frecuencia cardiaca en vivo en cada entrenamiento**, además de pasos, frecuencia cardiaca,
sueño, estrés, oxígeno en sangre, frecuencia cardiaca en reposo y los entrenamientos del reloj con sus rutas GPS y su
frecuencia cardiaca.

Este plugin se hizo a partir del proyecto de código abierto Gadgetbridge y **todavía no se ha probado en un reloj
real**. Si algo no funciona, envía el **registro de conexión** (ver abajo).

## Antes de vincular: la clave de autenticación

Un reloj con Zepp OS solo habla con una app que conoce su **clave de autenticación**, un secreto de 32 letras y números.
La app Zepp la crea al vincular el reloj y la guarda en tu cuenta Amazfit.

1. Vincula el reloj una vez con la app **Zepp** y una cuenta Amazfit, como dice la caja del reloj.
2. Obtén la clave de tu cuenta. La forma más fácil necesita una computadora: sigue los pasos de la página de
   Gadgetbridge **gadgetbridge.org/basics/pairing/huami-xiaomi-server**. Ahí inicias sesión en **watchface.zepp.com**
   con la misma cuenta y ejecutas un pequeño script que lista tus relojes; la clave aparece como `auth_key`. Las
   herramientas gratuitas **huami-token** y **huafetcher** también la obtienen.
3. **Nunca quites el reloj de Zepp** después, ni lo restablezcas: las dos cosas crean una clave nueva, y KinAttic
   necesita la nueva.

## Vincular

1. El reloj habla con una sola app a la vez. En el teléfono, quítale a la app Zepp el permiso de **Dispositivos
   cercanos** (Ajustes de Android › Apps › Zepp › Permisos), o desinstala Zepp. Quitar la app no cambia la clave; quitar
   el reloj dentro de ella sí.
2. Abre la página de este plugin y toca **Buscar** con el reloj junto al teléfono.
3. Toca tu reloj y escribe la clave de autenticación. Puede empezar con `0x`; los espacios no importan. La primera conexión tarda hasta medio
   minuto, porque KinAttic crea su propia clave para el reloj; las siguientes, unos segundos.
4. Si el reloj rechaza la clave, obtenla de nuevo de tu cuenta (paso 2 de arriba), toca **Olvidar** en la página del
   plugin y vincula otra vez.

La primera sincronización lee hasta los últimos 7 días, hasta donde el reloj todavía los tenga, y puede tardar unos
minutos. Después, KinAttic sincroniza al conectarse, después de cada entrenamiento y con **Sincronizar ahora**. Lo que
se copió queda marcado en el reloj como guardado, como hace Gadgetbridge.

## Notificaciones del teléfono

KinAttic puede mostrar las notificaciones del teléfono en el reloj: mensajes (WhatsApp y otros), correos y llamadas.

1. En la página del reloj en KinAttic, activa **Mostrar notificaciones del teléfono** en la tarjeta **Notificaciones del teléfono**.
2. Toca **Permitir acceso a las notificaciones** y activa KinAttic en la lista de Android. Si Android dice que el ajuste está restringido (lo hace con las apps instaladas desde un archivo), abre Ajustes de Android › Apps › KinAttic, toca ⋮ arriba a la derecha, elige **Permitir ajustes restringidos** y vuelve a intentarlo.
3. Las apps aparecen en la tarjeta después de su primera notificación. Toca las que quieras; con **Todo**, le llegan las notificaciones de todas las apps.

Mientras esto está activo, el reloj sigue conectado, también con KinAttic cerrada, para que las notificaciones lleguen enseguida. Lo que silenciaste en el teléfono sigue en silencio. Una llamada suena en el reloj hasta que la contestas o termina, y lo mismo una alarma o un temporizador hasta que lo detienes en el teléfono. Contestar, rechazar o responder desde el reloj aún no funciona, y el reloj muestra un ícono general en vez del de la app. Aún no se probó en un reloj real.

## Pantalla de entrenamiento en el reloj

KinAttic pone en el reloj una pequeña app propia, llamada **KinAttic**, la primera vez que el reloj se conecta. Su página en
KinAttic lo muestra en la tarjeta **App del reloj**, con un botón para enviarla de nuevo.

1. Empieza un entrenamiento en el teléfono, de cualquier deporte: una rodada en el rodillo, una rodada al aire libre, una
   carrera, una sesión de gimnasio o un deporte de un plugin.
2. En el reloj, abre **KinAttic** desde la lista de apps.
3. El reloj muestra el tiempo, el número principal con su objetivo, dos números más, el paso actual con su cuenta atrás y
   el anillo de cuánto falta, y lo que sigue. Desliza hacia abajo para ver los botones: las mismas acciones que el deporte
   ofrece para los botones de control, como **Pausa**, **Siguiente intervalo**, subir y bajar la potencia o marcar una serie.

El reloj se queda conectado mientras corre un entrenamiento, para que la pantalla se mantenga al día. Enviar la app tarda
un minuto; deja el reloj cerca del teléfono. Todavía no probado en un reloj real: si la app no llega o se queda en
"Esperando a KinAttic en el teléfono", envía el registro de conexión.

## Bueno saber

- La **frecuencia cardiaca en vivo** cuenta como la de una banda de pecho: se registra con el entrenamiento y se usa
  para zonas y calorías. Si también usas una banda, cuenta la banda y el reloj completa cuando ella se pierde.
- Los **entrenamientos grabados en el reloj**, también sin el teléfono, llegan con la siguiente sincronización: deporte,
  tiempo, distancia, pasos, calorías, frecuencia cardiaca y la ruta GPS. Si vinculas una banda de pecho con el propio
  reloj, el reloj guarda en el entrenamiento la frecuencia cardiaca de la banda, y eso es lo que recibe KinAttic.
- **Fútbol** y otros deportes que no tienen equivalente en KinAttic llegan como entrenamiento con su nombre, como Fútbol
  o Fútbol sala.
- El **sueño** llega como sueño ligero, profundo y REM, estimado a partir de los minutos del reloj como lo hace
  Gadgetbridge. La puntuación de sueño de la app Zepp no está disponible.
- Las **actualizaciones del reloj** siguen llegando por la app Zepp. Vuelve a darle el permiso para una actualización,
  sin quitar el reloj ahí, y luego quítaselo otra vez.
- El clima y las esferas no se envían al reloj.
- **Balance 2 y firmware nuevo:** Gadgetbridge cuenta que un Balance 2 con firmware 3.30.2.1 o más nuevo a veces solo
  se conecta por Bluetooth clásico, que los plugins no pueden usar. Si el tuyo no se conecta, envía el registro de conexión.
- **Copiar registro de conexión**, al final de la página, ayuda a encontrar por qué algo no funciona.

El código de conexión viene del proyecto de código abierto Gadgetbridge (AGPL-3.0).
