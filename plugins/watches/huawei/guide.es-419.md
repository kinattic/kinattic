KinAttic puede conectarse por sí solo a una **Huawei Band 4 Pro**, sin Huawei Health ni Gadgetbridge. Obtienes
**frecuencia cardiaca en vivo en cada entrenamiento** (carreras, caminatas, rodadas, gym y deportes instalados que la
usan), además de pasos, frecuencia cardiaca, sueño y entrenamientos con sus rutas.

Una pulsera vinculada antes de que esto fuera un archivo de plugin sigue vinculada: instala el archivo y KinAttic
continúa con la misma clave y los mismos datos.

## Vincularla

1. La pulsera se conecta a una sola app a la vez. Si está vinculada con Gadgetbridge o Huawei Health, sincronízala ahí
   por última vez y luego quítala de esa app o apaga su conexión Bluetooth.
2. Abre la página de este plugin y toca **Buscar** con la pulsera junto al teléfono. La búsqueda dura hasta 30 segundos.
   Una pulsera que otra app u otro teléfono tiene conectada queda oculta o aparece con un aviso: desconéctala primero
   ahí.
3. Toca tu pulsera. Si muestra una pregunta, confírmala en su pantalla.
4. Si la pulsera se niega, restablécela (en la pulsera: **Ajustes › Sistema › Restablecer**) y vincúlala de nuevo. Al
   restablecerla se borra lo que guarda.

KinAttic mantiene la pulsera conectada mientras la app está abierta y durante los entrenamientos. Sincroniza al
conectarse (como máximo cada 10 minutos), después de cada entrenamiento y con **Sincronizar ahora**. La primera
sincronización lee hasta 30 días, si la pulsera todavía los tiene, y puede tardar unos minutos.

## Notificaciones del teléfono

KinAttic puede mostrar las notificaciones del teléfono en la pulsera: mensajes (WhatsApp y otros), correos y llamadas.

1. En la página de la pulsera en KinAttic, activa **Mostrar notificaciones del teléfono** en la tarjeta **Notificaciones del teléfono**.
2. Toca **Permitir acceso a las notificaciones** y activa KinAttic en la lista de Android. Si Android dice que el ajuste está restringido (lo hace con las apps instaladas desde un archivo), abre Ajustes de Android › Apps › KinAttic, toca ⋮ arriba a la derecha, elige **Permitir ajustes restringidos** y vuelve a intentarlo.
3. Las apps aparecen en la tarjeta después de su primera notificación. Toca las que quieras; con **Todo**, le llegan las notificaciones de todas las apps.

Mientras esto está activo, la pulsera sigue conectada, también con KinAttic cerrada, para que las notificaciones lleguen enseguida. Lo que silenciaste en el teléfono sigue en silencio. Una llamada suena en la pulsera hasta que la contestas o termina, y lo mismo una alarma o un temporizador hasta que lo detienes en el teléfono. Las demás notificaciones quedan en la pulsera hasta que las leas allí. Contestar, rechazar o responder desde la pulsera aún no funciona.

## Bueno saberlo

- **La frecuencia cardiaca en vivo** cuenta como una banda de pecho: se registra con el entrenamiento y se usa para las
  zonas y las calorías. Si también llevas una banda, cuenta la banda, y la pulsera la reemplaza cuando falla. Cuando los
  valores en vivo se detienen, KinAttic se los pide otra vez a la pulsera.
- **Frecuencia cardiaca entre entrenamientos** es lo que la pulsera mide por sí sola: **Cada 10 minutos** (cambia a cada
  segundo cuando haces ejercicio intenso), **Cada segundo** si la pulsera lo ofrece, que gasta la batería mucho más
  rápido, o **No medir**, que te deja sin frecuencia en reposo. La pulsera solo conoce estos pasos, y valen también
  cuando el teléfono está lejos. Durante un entrenamiento de KinAttic siempre mide de forma continua.
- **Oxígeno en sangre**: las pulseras que pueden medirlo solas lo miden todo el día. Otras, como la Band 4 Pro, solo
  miden cuando inicias una medición en la pulsera (su app de SpO2); después toca **Sincronizar ahora** para traer el
  valor. Medir la frecuencia cardiaca cada segundo no mide el oxígeno en sangre.
- **El sueño** llega como sueño ligero y profundo. El análisis más fino de la pulsera necesita Huawei Health y no está
  disponible aquí.
- **Las notificaciones** del teléfono solo llegan a la pulsera si las activas (ver arriba); antes de eso se encargaban Gadgetbridge o Huawei Health.
- **El GPS** nunca se envía en vivo. Si también inicias en la pulsera un entrenamiento al aire libre, su ruta llega con
  la siguiente sincronización. Huawei Health además le envía a la pulsera datos de satélites para que encuentre su
  posición más rápido. KinAttic no los tiene, así que la primera señal GPS de la pulsera puede tardar más.
- **Copiar registro de la conexión**, al final de la página, ayuda a averiguar por qué algo no funciona.
- Lo que ya había llegado por Health Connect se queda, y los días, noches y entrenamientos que ambos conocen cuentan una
  sola vez.

El código de la conexión viene del proyecto de código abierto Gadgetbridge (AGPL-3.0).
