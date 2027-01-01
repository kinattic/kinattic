# API de plugins

Un plugin le enseña algo nuevo a KinAttic. Hay dos tipos:

| Tipo | Qué es | Ejemplo |
| --- | --- | --- |
| **Deporte** (una fuente de información) | Describe un deporte y calcula la energía que requiere | [tennis.fittrack](../../plugins/examples/tennis.fittrack), y con todo lo que un deporte puede medir [soccer.fittrack](../../plugins/examples/soccer.fittrack) |
| **Dispositivo** (una fuente de datos) | Describe un aparato, el marcador biológico que mide y qué le hace ese marcador al balance de energía | [thermometer.fittrack](../../plugins/examples/thermometer.fittrack), y con código propio [renpho-scale.fittrack](../../plugins/examples/renpho-scale.fittrack), [paired-sensor.fittrack](../../plugins/examples/paired-sensor.fittrack), para los botones de un control [zwift-click.fittrack](../../plugins/examples/zwift-click.fittrack), y para un reloj [garmin-watch.fittrack](../../plugins/examples/garmin-watch.fittrack) |

Un plugin es **un solo archivo `.fittrack`** que puedes escribir en un editor de texto. Contiene
descripciones y fórmulas. Solo un dispositivo con un protocolo Bluetooth propio
necesita además [código](#código-para-el-protocolo-propio-de-un-dispositivo), que se ejecuta aislado: puede
hablar con ese único dispositivo y con nada más, así que ningún plugin puede llegar a tus datos, a la
red ni al teléfono, y ninguno necesita firma. La app hace el resto: dibuja las
tarjetas y los formularios, se encarga del Bluetooth, sigue las sesiones, guarda los resultados y actualiza tus metas.

**Contenido:** [Qué debe aportar un plugin](#qué-debe-aportar-un-plugin-para-el-avance-de-las-metas) ·
[Qué agrega a las pantallas](#qué-agrega-un-plugin-a-las-pantallas) · [Partes y requisitos](#qué-debe-traer-cada-tipo) · [Mediciones](#mediciones) · [Cómo se conectan](#cómo-se-conectan-deportes-y-dispositivos) · [Instalar](#instalar-un-plugin) · [El archivo](#el-archivo) · [Deportes](#plugins-de-deporte) ·
[Seguimiento en vivo](#seguir-un-deporte-en-vivo) · [Dispositivos](#plugins-de-dispositivo) · [Código de dispositivo](#código-para-el-protocolo-propio-de-un-dispositivo) · [Pulseras y relojes](#pulseras-y-relojes) · [Controles](#controles-y-acciones-de-los-deportes) · [Su guía](#la-guía-que-trae-un-plugin) · [Fórmulas](#fórmulas) · [Pruebas de conformidad](#pruebas-de-conformidad) ·
[Límites](#límites) · [Plugins integrados](#plugins-integrados-en-el-código)

## Qué debe aportar un plugin para el avance de las metas

Este es el cálculo que la app hace para cada día:

```
gasto    = gasto en reposo x factor de vida diaria   del perfil corporal y el peso
         + kcal activas de cada entrenamiento         <- plugins de DEPORTE
         + efecto de las lecturas de los aparatos     <- plugins de DISPOSITIVO
balance  = comida ingerida - gasto
kg/sem.  = balance diario promedio x 7 / 7700
```

El balance aparece en Inicio y en Historial. Los kg por semana, el promedio de los
últimos 14 días (3 o más con comida registrada), son una de las dos fuentes de la proyección de peso.
La otra es la tendencia de 3 o más pesajes repartidos en al menos 7 días de las últimas 4 semanas. Con
las dos, la más segura cuenta más.

Por eso cada tipo de plugin le debe a la app **un número**:

| | Un deporte debe aportar | Un dispositivo debe aportar |
| --- | --- | --- |
| **El número** | `energy.activeKcal`: kcal quemadas **por encima del reposo** en toda la sesión | `effect.kcalPerDay`: kcal que las lecturas del día suman al gasto de ese **día** (o le quitan, si es negativo) |
| **No debe incluir** | El gasto en reposo. La app ya lo suma, así que contarlo aquí sería contarlo dos veces. Con valores MET, usa `met - 1` | El caso normal. Una lectura `normal` debe dar 0 |
| **Límites** | De 0 a 25 MET (`24 x kg x horas`) | Como máximo la mitad del gasto en reposo del día, hacia arriba o hacia abajo |
| **También es obligatorio** | `countsAs`, para que la sesión sume en el total semanal correcto | `marker` con `unit`, `min`, `max` y `normal`, para descartar lecturas erróneas |
| **Tus ajustes** | Se pueden usar en la fórmula por su `key` | Se pueden usar en la fórmula por su `key` |
| **Prueba** | Uno o más `tests` con las kcal esperadas | Uno o más `tests` con las kcal esperadas |

**La única excepción:** un dispositivo que mide algo que las metas ya leen
puede nombrarlo en `marker.measurement` **(10)** y omitir `effect`. Entonces la app usa la
lectura directamente:

| `measurement` | Unidad | Qué mueve |
| --- | --- | --- |
| `BODY_WEIGHT` | kg | Avance y tendencia de la meta de peso, gasto en reposo, calorías de los deportes. El dispositivo es una báscula, ver abajo |
| `RESTING_HEART_RATE` | lpm | Calorías calculadas a partir de la frecuencia cardíaca |

Los archivos para `api` 9 y anteriores llaman a este campo `metric`.

Un dispositivo con `"measurement": "BODY_WEIGHT"` se trata como la báscula incluida: tiene un lugar en la
pestaña **Pesarse**, conserva las tarjetas de peso en Inicio, y cada lectura muestra el aviso **Pesaje guardado**.

**Lo que la app le da al plugin**, para que nunca tengas que pedirlo:

| Valor | Para | De dónde viene | Si falta |
| --- | --- | --- | --- |
| `minutes` | deportes | El formulario de registro, o el tiempo seguido en vivo | La sesión no se puede guardar |
| `effort` | deportes | El formulario de registro: ligero 0.75, moderado 1, intenso 1.25 | Moderado |
| `weightKg` | ambos | El pesaje más reciente (para un dispositivo, el más reciente de ese día) | Deportes: 70 kg. Dispositivos: no se cuenta ningún efecto |
| `heartRateAvg` | deportes | Escrita en el formulario o medida en vivo, lpm | 0 |
| `distanceKm` | deportes | El formulario de registro, el GPS o un sensor de velocidad | 0 |
| `heartRateKcal` | deportes | Kcal activas de la fórmula de frecuencia cardíaca de la app, para la frecuencia promedio y el perfil corporal | 0 |
| `restingKcalPerDay` | dispositivos | Perfil corporal y peso (Mifflin-St Jeor) | No se cuenta ningún efecto |
| `average`, `lowest`, `highest`, `latest`, `count` | dispositivos | Las lecturas de ese día | Sin lecturas no hay efecto |
| `normal` | dispositivos | Tu propio `marker.normal` | Obligatorio |

## Qué debe traer cada tipo

Cada plugin cumple uno de estos papeles, y la app pide lo que ese papel necesita. El número entre paréntesis es la versión de
`api` que trajo un campo.

| Papel | Qué hace | Obligatorio | Opcional |
| --- | --- | --- | --- |
| **Deporte** | Registra entrenamientos | `name`, `countsAs`, `energy`, `ui` con ícono y colores, `prompt`, `guide` **(8)**, `tests` | `inputs`, `live` (datos que acepta, resultados, pausa), `plan` **(10)**, tarjeta de Inicio, pestaña, ajustes |
| **Dispositivo que mide** | Da lecturas, y valores en vivo a los entrenamientos | `name`, `marker` con una `measurement` **(10)**, una entrada (`bluetooth`, `code` o `manualEntry`), `effect` o una medición que usan las metas, `ui`, `prompt`, `guide` | Valores en vivo de su código, tarjeta de Inicio, pestaña, ajustes |
| **Pulsera o reloj** **(9)** | Entrega días, noches y entrenamientos | `name`, `watch` con los pasos para vincular, `code`, `ui`, `guide` | Valores en vivo de su código, ajustes |
| **Control** **(7)** | Tiene botones para un entrenamiento | `name`, `code` con `controls`, `ui`, `guide` | Ajustes |

Lo que nadie tiene que traer, porque la app lo hace para todos los plugins: su página, el formulario de registro, el seguimiento en
vivo, el mapa y la ruta de un deporte que acepta `GPS`, el archivo GPX de una ruta, las gráficas, el Historial, **Datos
recopilados**, las copias de seguridad y compartir.

## Mediciones

Cada tipo de valor tiene un solo id y una sola unidad en la app, lo mida quien lo mida. Así un dispositivo y un deporte se
entienden sin saber el uno del otro.

- **Lo que la app conoce** tiene un id en mayúsculas: `HEART_RATE` (lpm), `POWER` (W), `CADENCE` (por minuto), `SPEED` (km/h) y
  `STEPS` durante un entrenamiento, `BODY_WEIGHT` (kg) y `RESTING_HEART_RATE` (lpm) como lecturas para las metas. Un reloj
  llena [más de ellos](#pulseras-y-relojes).
- **Todo lo demás** recibe un id en minúsculas con puntos, en `marker.measurement` **(10)**. Usa el acordado si está en esta
  tabla, con esta unidad. Si no, inventa uno de la misma forma, como `grip.strength`.

| Id | Unidad |
| --- | --- |
| `body.temperature`, `skin.temperature` | °C |
| `blood.glucose`, `blood.ketones`, `blood.lactate` | mmol/L |
| `blood.pressure.systolic`, `blood.pressure.diastolic` | mmHg |
| `muscle.oxygen` | % |

Dos plugins con el mismo id y la misma unidad miden lo mismo: comparten una entrada en **Datos recopilados** y una línea en las
gráficas, un deporte que acepta el id recibe la lectura más reciente de cualquiera, y si los dos tienen un `effect`, para el día
cuenta el promedio de los dos, no la suma.

## Cómo se conectan deportes y dispositivos

Un deporte y un dispositivo nunca se nombran. Cada uno dice qué tiene o qué necesita, por medición, y la app es el intercambio
entre los dos:

| Cuándo | Un dispositivo dice | Un deporte dice | Qué hace la app |
| --- | --- | --- | --- |
| **En vivo** | `gives` en su [código](#código-para-el-protocolo-propio-de-un-dispositivo) | `accepts` en [`live`](#seguir-un-deporte-en-vivo) | Conecta solo lo necesario, hace un valor de varios dispositivos y se lo da a las fórmulas cada segundo |
| **Una lectura**, como una temperatura | `marker.measurement` | El mismo id en `accepts` | Entrega la más reciente de las últimas 12 horas |
| **Después**, cuando una pulsera sincronizó | [Lo que guardó](#pulseras-y-relojes): latidos, pasos, velocidad, ruta | Los mismos `accepts` | Encuentra el entrenamiento por su hora, llena lo que faltaba y calcula las calorías una vez. Una segunda grabación nunca se suma |
| **Botones** | `controls` en su código | `controls` en `live` | Pasa los [comandos](#controles-y-acciones-de-los-deportes) que el entrenamiento acepta |

## Qué agrega un plugin a las pantallas

El plugin dice **qué** mostrar, en su bloque `ui`, y la app lo dibuja. Así
cada plugin encaja con el aspecto, el idioma y el tamaño de texto de la app, y con la pantalla
externa del Flip.

| Elemento | Campo | ¿Obligatorio? | Qué aportas |
| --- | --- | --- | --- |
| Ícono | `ui.icon` o `ui.iconPath` | **sí** | Un nombre de la lista de abajo, o tu propio dibujo |
| Colores | `ui.colors` | **sí** | Un color para el tema claro y otro para el oscuro, consulta [Colores](#colores) |
| Tarjeta en Inicio | `ui.homeCard` | no | De 1 a 3 números y, si quieres, una barra de progreso. Empieza apagada; sin este campo la app ofrece una tarjeta sencilla |
| Botón en la barra inferior | `ui.tab` | no | Un nombre de hasta 12 caracteres, y hasta 6 números para la parte de arriba de la página |
| Ajustes | `ui.settings` | no | Hasta 8 preguntas. Las fórmulas pueden usar las respuestas |

<img src="images/plugin-home.png" width="200" alt="Tarjetas de Inicio"> <img src="images/plugin-tennis.png" width="200" alt="Pestaña y página de tenis"> <img src="images/plugin-settings.png" width="200" alt="Ajustes"> <img src="images/plugin-thermometer.png" width="200" alt="Página del termómetro">

Sin pedirlo, cada plugin también recibe:

- **su propia página**, con sus números, un botón **Registrar actividad** o **Agregar una
  lectura**, todo lo registrado hasta ahora, la vinculación de dispositivos Bluetooth y sus
  ajustes detrás del engranaje. La abren la tarjeta de Inicio, el botón de la barra inferior y la
  **Configuración**.
- **un lugar en la lista Tarjetas de Inicio**, donde la persona enciende su tarjeta y
  la arrastra a su sitio. Toda tarjeta empieza apagada, así que instalar un plugin
  nunca cambia el Inicio de nadie. Si omites `homeCard`, la tarjeta muestra los
  últimos 7 días del deporte, o la última lectura del dispositivo y las de 7 y 30 días.
- **interruptores en sus ajustes** para su tarjeta de Inicio y su botón de la barra inferior.
  La barra inferior ya tiene ocho botones, así que pide una pestaña solo cuando la gente
  vaya a abrir la página a menudo.
- **deportes:** una tarjeta grande de inicio en Inicio, un lugar en **Registrar actividad** y un
  botón **Empezar** para [seguirlo en vivo](#seguir-un-deporte-en-vivo).

```
"ui": {
  "icon": "star",
  "colors": { "light": "#44700B", "dark": "#A3E635" },
  "homeCard": {
    "stats": [
      { "label": "This week", "value": "weekSessions", "unit": "x" },
      { "label": "Burnt", "value": "weekKcal", "unit": "kcal" }
    ],
    "progress": "weekSessions / weeklyGoal"
  },
  "tab": { "label": "Squash", "stats": [{ "label": "Last 30 days", "value": "monthSessions" }] },
  "settings": [
    { "key": "weeklyGoal", "label": "Sessions per week to aim for", "min": 1, "max": 14, "default": "2" }
  ]
}
```

**Íconos:** `bike`, `dumbbell`, `food`, `flame`, `scale`, `heart`, `bolt`, `moon`,
`steps`, `watch`, `clock`, `sparkle`, `run`, `route`, `star`. Para uno propio, pon
datos de trazado SVG en `iconPath`: una cuadrícula de 24 x 24, dibujada con líneas de 2 de ancho, con un espacio
o una coma entre todos los números.

### Colores

La app tiene un tema claro y uno oscuro, y la persona elige uno o deja que
decida el teléfono. Cada plugin tiene que traer su color para los dos:

```
"colors": { "light": "#44700B", "dark": "#A3E635" }
```

| Campo | ¿Obligatorio? | Significado |
| --- | --- | --- |
| `colors.light` | **sí** | Se usa sobre las tarjetas blancas (`#FFFFFF`) del tema claro |
| `colors.dark` | **sí** | Se usa sobre las tarjetas casi negras (`#16161B`) del tema oscuro |

Cada uno se escribe como `#RRGGBB`. La app lo usa para tu ícono, el primer número, la
barra de progreso, la etiqueta y los botones, y elige negro o blanco para el texto de un botón.

- **El contraste con la tarjeta debe ser de al menos 3 a 1** (WCAG 2), o el plugin
  no se instala. Desde 4.5 a 1 también se lee bien el texto pequeño; por debajo,
  `checkPlugin` muestra una nota.
- Rara vez un solo color sirve para los dos. Uno brillante que resalta sobre negro es demasiado pálido
  sobre blanco: usa el mismo tono, pero más profundo, para `light`. El blanco, el negro o el
  color de las tarjetas no pueden pasar en ambos.
- `colors` necesita `"api": 3`.

Estos son los pares de la propia app, por si quieres que tu plugin combine con una de sus áreas:

| Se usa para | `light` | `dark` |
| --- | --- | --- |
| La app misma | `#2B5BE0` | `#4F7CFF` |
| Actividades, gasto | `#B83E14` | `#FF6B3D` |
| Rodadas | `#4350DB` | `#5B6CFF` |
| Fuerza | `#C8234F` | `#FF4D7E` |
| Comida | `#0B7541` | `#2FD27A` |
| Peso | `#0A6C8C` | `#3CC8F0` |
| Avisos | `#875900` | `#FFC145` |
| Asistente | `#7436D1` | `#B07CFF` |
| Pulsera y reloj | `#9B1FB0` | `#E879F9` |
| Carreras | `#44700B` | `#A3E635` |

**Los plugins anteriores a la API 3** nombraban un solo color, como `"color": "lime"`. Los
que ya están instalados siguen funcionando, con el par de la app para ese nombre, y
vuelven desde una copia de seguridad. Para volver a instalar o compartir un archivo así, cambia `color` por
`colors`, pon `"api": 3` y sube `version`.

### Números y ajustes

Los **números** (`stats`) tienen un `label`, un `value` ([fórmula](#fórmulas)) y, si
quieres, `unit` y `decimals` (de 0 a 3). `progress` es una fórmula de 0 a 1. Ambos
pueden usar tus ajustes y:

| Deportes | Significado |
| --- | --- |
| `todayMinutes`, `todayKcal` | Hoy |
| `weekSessions`, `weekMinutes`, `weekKcal` | Los últimos 7 días |
| `monthSessions`, `monthMinutes`, `monthKcal` | Los últimos 30 días |
| `totalSessions` | Desde siempre |
| `lastMinutes`, `lastKcal`, `daysSinceLast` | La sesión más reciente |

| Dispositivos | Significado |
| --- | --- |
| `latest`, `hoursSinceLatest` | La lectura más reciente |
| `todayAverage`, `todayLowest`, `todayHighest`, `todayCount` | Las lecturas de hoy |
| `weekAverage`, `monthAverage` | Los últimos 7 y 30 días |
| `todayKcal` | El efecto en el gasto de hoy |
| `normal` | Tu `marker.normal` |

Un número que todavía no existe, como `latest` antes de la primera lectura,
se muestra como un guion.

Los **ajustes** se escriben como las [preguntas de un deporte](#plugins-de-deporte), como una
elección o un número. La diferencia: una pregunta se hace cada vez, un ajuste
se pregunta una sola vez. El termómetro usa uno para la temperatura en la que empieza la
fiebre. Cuando cambia un ajuste, el efecto de un dispositivo se vuelve a calcular también para los días
pasados, mientras que las sesiones registradas conservan sus calorías.

## Qué le cuenta un plugin al asistente de IA

En la pestaña Asistente, la persona elige qué información va con una solicitud a la
IA. Cada plugin instalado es una entrada en esa elección, y **empieza
apagada**: nada de lo que registró se envía hasta que la persona lo agrega.

El plugin aporta `prompt`:

| Campo | ¿Obligatorio? | Qué aportas |
| --- | --- | --- |
| `prompt.label` | **sí** | El nombre en la lista, hasta 40 caracteres, también traducido |
| `prompt.about` | **sí** | Qué son los datos y qué significan para un plan, para la IA: en inglés, una línea, de 20 a 300 caracteres |
| `prompt.stats` | no | Hasta 6 números, escritos como los de las [pantallas](#qué-agrega-un-plugin-a-las-pantallas), con los mismos valores |

```
"prompt": {
  "label": "Squash sessions",
  "about": "Squash the person played. It is hard interval work for the legs, so plan leg training around it.",
  "stats": [{ "label": "Sessions in 7 days", "value": "weekSessions" }]
}
```

La app agrega los datos por su cuenta:

- **deportes:** cada sesión de las últimas 4 semanas (20 como máximo) con fecha, minutos,
  kcal, frecuencia cardíaca, esfuerzo y las respuestas a tus preguntas.
- **dispositivos:** la lectura promedio, la más baja y la más alta de cada uno de los últimos 14
  días, con la unidad y tu `normal`.

En el ejemplo de tenis, la IA recibe:

```
Tennis: Tennis the person played, logged by hand. Singles is hard interval work ...
Sessions in 7 days 2, Weekly goal 2 sessions, Active energy in 7 days 910 kcal
Sessions in the last 4 weeks: 4
- 2026-12-16 75 min, 303 kcal, effort moderate, How you played: Doubles, Breaks: 0 min
```

Un plugin sin nada registrado no envía nada. Ninguna entrada pasa de 4,000
caracteres (unos 1,000 tokens), porque cada token cuenta para los límites de IA
de la persona.

Los **plugins integrados en Kotlin** sobrescriben `SourcePlugin.promptInfo` y devuelven
cualquier cantidad de elementos `PromptInfo`, cada uno con una `key` fija, un `title` y una
`description` traducidos, y una función que escribe el texto. `PromptTexts` en `insights`
tiene los habituales, como los entrenamientos de un plugin.

## Instalar un plugin

1. Pasa el archivo `.fittrack` al teléfono (WhatsApp, correo, una descarga).
2. Tócalo, o abre **el engranaje de Inicio › Plugins › Instalar un plugin**.
3. La app hace las [pruebas de conformidad](#pruebas-de-conformidad). Pone a prueba el plugin, lo que puede tardar
   unos segundos, así que una barra muestra qué prueba está en curso. Si todas pasan,
   ves lo que hace el plugin y un botón **Instalar**. Si una falla, ves
   cuál y por qué, y no se instala nada.
4. Una vez instalado, **Abrir** va a la página del plugin y **Cerrar** te deja donde estás.

<img src="images/plugin-install.png" width="200" alt="Pruebas superadas"> <img src="images/plugin-refused.png" width="200" alt="Pruebas fallidas">

Después:

- Aparece su botón en la barra inferior, si tiene uno. Su tarjeta de Inicio espera en la
  lista **Tarjetas de Inicio** hasta que la persona la enciende.
- Un **deporte** está en **Registrar actividad** en Inicio, con sus propias
  preguntas. Reemplaza a un deporte incluido con el mismo nombre.
- Un **dispositivo** que se vincula está en **Configuración › Vincular un dispositivo** y después en **Configuración ›
  Dispositivos**, donde uno con lecturas escritas a mano está desde el principio. En su página se agregan y borran lecturas.
- Todo lo que guardó el plugin tiene por sí solo una página de **Datos recopilados**: abre
  **Configuración › Todos los datos** y toca su nombre. El archivo no necesita nada para eso.

Los plugins instalados se pueden apagar, compartir y borrar en **Plugins y
contenido**, y las copias de seguridad los incluyen con su versión. Un plugin que esta versión
de la app no puede usar se omite al restaurar y se nombra en el informe de la restauración.
Las sesiones conservan las calorías con las que se
registraron, pase lo que pase con el plugin. Las lecturas de dispositivos también se conservan, pero
su efecto se calcula de nuevo cada vez: apagar un plugin lo mantiene,
borrar el plugin lo quita hasta que lo instales otra vez.

## El archivo

La parte exterior es la misma que en los [paquetes de contenido](content-packs.md#el-archivo):

| Campo | ¿Obligatorio? | Significado |
| --- | --- | --- |
| `format`, `formatVersion` | sí | `fittrack-pack` y `1` |
| `id` | sí | Minúsculas, dígitos, `.`, `-`, `_`. No lo cambies nunca: los datos guardados le pertenecen |
| `version` | no (1) | Súbela con cada cambio. Las versiones anteriores se rechazan |
| `name`, `description`, `author` | sí | Se muestran antes de instalar |
| `attribution`, `license`, `licenseUrl` | no | Di de dónde vienen tus números |
| `content` | sí | `{ "sports": [ uno ] }` o `{ "devices": [ uno ] }`, nada más |
| `translations` | no | Español (`es-419`) y alemán (`de`) para cualquier texto del archivo |

Dentro del plugin, un campo que la app no conoce es un error. Así se detectan
los errores de tecleo.

## Plugins de deporte

Un archivo completo que se puede instalar:

```json
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-squash",
  "version": 1,
  "name": "Squash",
  "description": "Squash, friendly or as a match.",
  "author": "Your name",
  "content": {
    "sports": [
      {
        "api": 10,
        "name": "Squash",
        "countsAs": "OTHER",
        "inputs": [
          {
            "key": "met",
            "label": "How you played",
            "options": [
              { "id": "friendly", "label": "Friendly", "value": 7.3 },
              { "id": "match", "label": "Match", "value": 12 }
            ],
            "default": "friendly"
          }
        ],
        "energy": { "activeKcal": "(met * effort - 1) * weightKg * minutes / 60" },
        "ui": {
          "icon": "bolt",
          "colors": { "light": "#875900", "dark": "#FFC145" },
          "homeCard": { "stats": [{ "label": "This week", "value": "weekKcal", "unit": "kcal" }] }
        },
        "guide": {
          "en": [
            "This plugin tracks squash, friendly or as a match. Tap **Start**, say how you play, and tap **Finish** at the end.",
            "Calories come from your weight, the effort and the time."
          ]
        },
        "prompt": {
          "label": "Squash sessions",
          "about": "Squash the person played. It is hard interval work for the legs, so plan leg training around it.",
          "stats": [{ "label": "Sessions in 7 days", "value": "weekSessions" }]
        },
        "tests": [
          { "minutes": 60, "weightKg": 70, "expectKcal": 441 },
          { "minutes": 30, "weightKg": 70, "inputs": { "met": "match" }, "expectKcal": 385 }
        ]
      }
    ]
  }
}
```

| Campo | ¿Obligatorio? | Significado |
| --- | --- | --- |
| `api` | sí | `3`, la versión que trajo `colors`, `4` para todo lo marcado con **(4)** abajo, `5` para todo lo marcado con **(5)**, `6` para todo lo marcado con **(6)**, `8` para todo lo marcado con **(8)**, o `10` para todo lo marcado con **(10)**. Usa `10` para un plugin nuevo. Una app demasiado antigua te lo dice |
| `name` | sí | El deporte |
| `countsAs` | sí | `RUNNING`, `CYCLING`, `WALKING`, `STRENGTH`, `SWIMMING`, `HIKING` u `OTHER` |
| `inputs` | no | Hasta 8 preguntas además de duración, esfuerzo y frecuencia cardíaca |
| `energy.activeKcal` | sí | [Fórmula](#fórmulas) de las kcal por encima del reposo. Puede usar `minutes`, `effort`, `weightKg`, `heartRateAvg`, `heartRateKcal`, `distanceKm` y la `key` de cada pregunta |
| `live` | no | [Qué datos acepta mientras se juega y qué calcula](#seguir-un-deporte-en-vivo) |
| `plan` **(10)** | no | [Permite que el asistente de IA lo planee](#poner-un-deporte-en-los-planes) |
| `ui` | sí | [Ícono, color, tarjeta de Inicio, pestaña y ajustes](#qué-agrega-un-plugin-a-las-pantallas) |
| `prompt` | sí | [Qué recibe el asistente de IA](#qué-le-cuenta-un-plugin-al-asistente-de-ia) cuando la persona lo adjunta |
| `guide` **(8)** | desde `api` 8 | [Su parte de la guía de uso](#la-guía-que-trae-un-plugin) |
| `tests` | sí | Sesiones y las kcal que deben dar, con un margen de 1 |

Una **pregunta** (`inputs`) tiene una `key` (su nombre en la fórmula), un `label`, un `default` y
una de estas dos cosas:

- `options`: una elección. Cada una tiene un `id`, un `label` y el número (`value`) que
  recibe la fórmula. `default` es un `id`.
- `min` y `max`, y `unit` si quieres: un número para escribir. `default` es un
  número entre comillas, como `"0"`.

`"live": false` omite una pregunta cuando la sesión se sigue en vivo, para cosas
que solo se saben después, como los descansos. Entonces se usa el valor predeterminado. `"logged": false` **(4)**
la omite en **Registrar actividad**, para cosas que solo importan en vivo, como dónde está el teléfono.

Una **prueba** (`tests`) tiene `minutes`, `weightKg` y `expectKcal`, y si hace falta `effort`
(`LIGHT`, `MODERATE`, `HARD`), `inputs`, `settings`, `heartRateAvg`, `heartRateKcal` y `distanceKm`.

**Para seguir la frecuencia cardíaca**, usa `if(heartRateKcal > 0, heartRateKcal, <tu fórmula>)`,
como hace el ejemplo de tenis. Los valores MET de cientos de deportes están en el
[Compendium of Physical Activities](https://pacompendium.com/).

## Poner un deporte en los planes

Con `plan` **(10)**, el asistente de IA puede poner tu deporte en sus planes, junto a rodadas, carreras y fuerza:

```
"plan": {
  "about": "Tennis on a court. Singles is hard interval work for legs, shoulders and endurance; doubles and practice are lighter.",
  "minutes": 60
}
```

| Campo | Obligatorio | Significado |
| --- | --- | --- |
| `about` | sí | Una línea para la IA, de 20 a 300 caracteres en inglés: qué entrena, qué tan intenso es y qué conviene separar de él |
| `minutes` | no (60) | Cuánto dura una sesión normal, de 5 a 600 |

El asistente recibe también tus preguntas con sus opciones y las responde para cada día. En el plan, **Empezar** abre la página del
deporte con las respuestas puestas, y **Registrar como hecho** guarda la sesión con las calorías de tu fórmula. Un plan que llega
a alguien sin el plugin muestra la entrada, sin los botones.

## Seguir un deporte en vivo

Cada deporte tiene un botón **Empezar**. La app lleva el tiempo, sigue con la
pantalla apagada, sobrevive a que la cierren y guarda la sesión con sus calorías. Un
deporte sin bloque `live` acepta una frecuencia cardíaca y usa su fórmula `activeKcal`
para la sesión hasta el momento.

Con un bloque `live`, un deporte dice **qué datos acepta** y **qué
devuelve**:

```
dispositivos conectados -> app: un valor por tipo de dato -> tus fórmulas, cada segundo
historial, metas, pantalla <- app: totales, límites       <- calorías y resultados
```

```
"live": {
  "accepts": ["HEART_RATE"],
  "kcalPerMinute": "if(heartRateKcalPerMinute > 0, heartRateKcalPerMinute, (met * effort - 1) * weightKg / 60)",
  "results": [
    { "key": "hardMinutes", "label": "Hard minutes", "value": "heartRate >= hardFrom", "total": "sum", "unit": "min" }
  ],
  "stats": [{ "label": "Highest", "value": "heartRateMax", "unit": "bpm" }],
  "tests": [
    { "minutes": 60, "weightKg": 70, "expectKcal": 490, "expect": { "hardMinutes": 0 } }
  ]
}
```

| Campo | ¿Obligatorio? | Significado |
| --- | --- | --- |
| `accepts` | no (`HEART_RATE`) | Los tipos de datos que puede usar, ver abajo. Todo lo demás ni se le pasa ni se guarda con la sesión |
| `controls` **(8)** | no | [Comandos](#controles-y-acciones-de-los-deportes) de un control que acepta: `PAUSE` |
| `phone` **(5)** | no | Cuándo participan los sensores del propio teléfono, consulta [Sin el teléfono](#sin-el-teléfono) |
| `values` **(4)** | no | Hasta 32 pasos con nombre, `{ "key": ..., "value": fórmula }`, calculados en orden cada segundo. Los siguientes y todas las demás fórmulas en vivo pueden usarlos |
| `speedKmh` **(4)** | no | Fórmula de la velocidad como la ve tu deporte, por ejemplo sin el ruido del GPS o a partir de los pasos. La app suma con ella la distancia y la guarda para las gráficas. Necesita `GPS` o `SPEED` |
| `kcalPerMinute` | no | Fórmula de las kcal por encima del reposo, por minuto, en este instante. La app las suma. Un solo segundo puede llegar a 4 veces 25 MET, para un sprint, pero la sesión hasta el momento nunca pasa de 25 MET. Sin ella se usa `activeKcal` |
| `results` | no | Hasta 6 cosas, o 24 **(4)**, calculadas cada segundo y guardadas con la sesión, que se muestran en su página y en la lista de sesiones y se le dan al asistente de IA |
| `stats` | no | Hasta 4 números más para la pantalla en vivo |
| `tests` | con `kcalPerMinute` o `results` | Tramos con datos constantes y lo que debe salir |

**Lo que puede aceptar**, y los nombres que reciben las fórmulas:

| En `accepts` | Nombres | Viene de |
| --- | --- | --- |
| `HEART_RATE` | `heartRate` (lpm), `heartRateKcalPerMinute` (de la fórmula de frecuencia cardíaca de la app, necesita el perfil corporal) | Bandas de pecho, relojes que la comparten, plugins de dispositivo con [código](#código-para-el-protocolo-propio-de-un-dispositivo) |
| `POWER` | `power` (W) | Medidores de potencia, plugins de dispositivo |
| `CADENCE` | `cadence` (por minuto) | Sensores de cadencia, medidores de potencia, plugins de dispositivo |
| `SPEED` | `speedKmh`, `distanceKm` | Sensores de velocidad, plugins de dispositivo |
| `GPS` | `speedKmh`, `distanceKm` | El teléfono, que pide la ubicación al empezar la sesión, o una pulsera **(5)** |
| `ACCELERATION` **(4)** | `acceleration` (m/s², menor que 0 al frenar), `speedMeasured` (1 mientras algo mide la velocidad, para distinguir estar quieto de no tener GPS) | Se calcula de la velocidad de `GPS` o `SPEED`; también hay que aceptar uno de los dos |
| `STEPS` **(4)** | `stepsPerMinute` (en los últimos 8 segundos), `steps` (hasta el momento) | El contador de pasos del teléfono, que pide el permiso de actividad física al empezar la sesión, o una pulsera **(5)** |
| Una [medición](#mediciones) de un plugin de dispositivo, como `body.temperature` **(10)** | El id escrito en una palabra: `bodyTemperature` | Su lectura más reciente de las últimas 12 horas |

Un archivo anterior nombra en su lugar la `marker.key` del dispositivo, y eso solo funciona con ese dispositivo.

Las fórmulas también pueden usar `minutes` (hasta el momento), `effort`, `weightKg`,
`restingKcalPerMinute`, tus preguntas y tus ajustes. Los datos que nadie mide
en ese instante valen **0**, así que escribe `if(heartRate > 0, ..., ...)`. `stats` puede usar todo
eso, tus resultados por su `key`, `kcal`, `heartRateAvg` y `heartRateMax`,
y muestra un guion cuando faltan datos.

**Varios dispositivos para el mismo dato** se vuelven un solo valor antes de que tu fórmula lo
vea, también en las actividades propias de la app:

- Dos que coinciden con un margen del 10 %: el promedio.
- Dos que no coinciden: el más cercano al valor justo anterior, porque una banda que se resbala da saltos.
- Tres o más: el del medio.
- Un dispositivo que estuvo callado 5 segundos no cuenta. Una pulsera que informa con menos frecuencia tiene más tiempo.
- La frecuencia cardíaca de una pulsera solo cuenta mientras ninguna banda de pecho la tenga.
- Con `GPS` y `SPEED`, un sensor de velocidad también sigue con la distancia cuando no hay GPS.

Lo que midió cada dispositivo se guarda por separado.

**Los deportes y los dispositivos nunca se nombran entre sí.** Un deporte dice qué acepta (`accepts`), un
dispositivo dice qué da (`gives`), y la app los une. Durante una sesión solo se conectan los dispositivos
que miden algo que el deporte acepta, y solo a ellos se les pide medir. Un deporte sin `HEART_RATE` nunca
hace que una pulsera la mida.

**Frecuencia cardíaca después.** Si una sesión se siguió con el teléfono y la frecuencia cardíaca de una pulsera cubre al menos el 80 % de ella,
la app vuelve a ejecutar tus fórmulas cuando la pulsera se sincroniza, con su frecuencia cardíaca donde ninguna banda de pecho midió. Eso necesita
`HEART_RATE` en `accepts`. Actualiza las calorías y la frecuencia cardíaca promedio y máxima; tus demás resultados se quedan igual. Una entrada
de **Registrar actividad** recibe lo mismo desde la mitad del tiempo, por medio de `heartRateKcal` en `activeKcal`. No tienes que hacer
nada para eso.

#### Sin el teléfono

En muchos deportes nadie lleva el teléfono encima. `phone` **(5)** dice cuándo sí:

```json
"phone": { "gps": "phone == 1", "steps": "phone > 0" }
```

Ambas son fórmulas con tus preguntas y ajustes; aquí `phone` es una pregunta sobre dónde está. Cuando `gps` da 0, el
GPS del teléfono queda apagado y la app no pide la ubicación; lo mismo vale para `steps` y el contador de pasos. Sin este
campo, un deporte que los acepta siempre usa los del teléfono.

Cuando los dos están apagados, `GPS` y `STEPS` vienen de una pulsera conectada a KinAttic:

- Mientras está al alcance, `steps` y `stepsPerMinute` llegan en vivo, tal como los cuenta la pulsera. No hay velocidad en vivo.
- Cuando se sincroniza, la app recorre la sesión otra vez, segundo a segundo, con todo lo que registró la pulsera: la
  velocidad del GPS de un entrenamiento en la pulsera, o los pasos que guarda cada minuto, y su frecuencia cardíaca. Tus fórmulas calculan entonces
  de nuevo las calorías y los resultados, y se actualiza la sesión guardada.

No tienes que hacer nada para eso, siempre que tus fórmulas toleren que falten datos: revisa
`speedMeasured` y recurre a los pasos, como en [soccer.fittrack](../../plugins/examples/soccer.fittrack).

Un **resultado** (`results`) tiene `key`, `label`, `value` (fórmula), `unit`, `decimals` y un
`total`: `sum` (el valor es por minuto; una condición como `heartRate >= 150` suma
minutos), `average`, `highest` o `latest`. Nuevo en **(4)**:

- `count`: cuántas veces el valor pasó de 0 a otra cosa, como sprints con `speedKmh >= 25.2`.
- `changes`: cuántas veces cambió a otro valor, como cambios de ritmo con una zona de velocidad de 0 a 5.
- `minSeconds` (de 1 a 60): cuánto tiene que durar un valor para contar en estos dos, para que un parpadeo no cuente.
- `on`: una fórmula; el resultado se salta cada segundo en que vale 0, y se omite cuando no hubo ningún otro.
  Con `"on": "heartRate > 0"` nadie recibe "0 minutos intensos" solo por no llevar banda de pecho.
- `group`: un encabezado. El primer grupo es el resumen que se muestra en la lista de sesiones y se le da al asistente de IA; la página de la
  sesión los muestra todos.
- La fórmula puede usar `kcalPerMinute`, por ejemplo para repartir la energía por fase: `(zone == 1) * kcalPerMinute` con `sum`.

Una **prueba en vivo** tiene `minutes`, `weightKg`, `expectKcal`, y si hace falta `data`
(como `{ "HEART_RATE": 155 }`; para `GPS`, una velocidad en km/h), `expect` (claves de resultados
y sus totales), `effort`, `inputs` y `settings`. En lugar de `data` constantes, `pattern` **(4)** da tramos que se repiten
hasta que se acaba el tiempo: `[{ "seconds": 20, "data": { "GPS": 5 } }, { "seconds": 5, "data": { "GPS": 27 } }]`. Las calorías por frecuencia cardíaca se
calculan para un hombre de 40 años que mide 1.75 m. Los resultados pueden variar un 0.5 %, porque la
app trabaja segundo a segundo.

## Plugins de dispositivo

Un archivo completo que se puede instalar, para una báscula cuyas lecturas se escriben a mano o vienen
del servicio estándar Bluetooth Weight Scale:

```json
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-scale",
  "version": 1,
  "name": "Standard Bluetooth scale",
  "description": "Weigh-ins from a scale with the Bluetooth Weight Scale service.",
  "author": "Your name",
  "content": {
    "devices": [
      {
        "api": 10,
        "name": "Standard Bluetooth scale",
        "models": ["Scales with the Weight Scale service (0x181D)"],
        "marker": { "key": "weight", "name": "Weight", "unit": "kg", "min": 20, "max": 300, "normal": 70, "decimals": 1, "measurement": "BODY_WEIGHT" },
        "bluetooth": {
          "service": "181D",
          "characteristic": "2A9D",
          "mode": "indicate",
          "fields": {
            "flags": { "offset": 0, "type": "uint8" },
            "raw": { "offset": 1, "type": "uint16" }
          },
          "value": "if(bit(flags, 0), raw * 0.01 * 0.45359237, raw * 0.005)",
          "tests": [{ "hex": "00 80 3E", "expect": 80 }]
        },
        "ui": { "icon": "scale", "colors": { "light": "#0A6C8C", "dark": "#3CC8F0" } },
        "guide": {
          "en": [
            "This plugin saves your weight from a scale with the Bluetooth Weight Scale service, or typed in.",
            "Tap **Pair a device** once. After that, open KinAttic and step on the scale."
          ]
        },
        "prompt": { "label": "Scale weigh-ins", "about": "Body weight from the person's scale. Use the trend over days, not single readings." }
      }
    ]
  }
}
```

| Campo | ¿Obligatorio? | Significado |
| --- | --- | --- |
| `api` | sí | `3`, la versión que trajo `colors`, `6` para todo lo marcado con **(6)** abajo, `7` para todo lo marcado con **(7)**, `8` para todo lo marcado con **(8)**, `9` para todo lo marcado con **(9)**, `10` para todo lo marcado con **(10)**, `11` para todo lo marcado con **(11)**, `12` para todo lo marcado con **(12)**, `13` para todo lo marcado con **(13)**, `14` para todo lo marcado con **(14)**, `15` para todo lo marcado con **(15)**, o `16` para todo lo marcado con **(16)**. Usa `16` para un plugin nuevo |
| `name`, `models` | `name` | El dispositivo, y qué modelos funcionan |
| `marker` | sí, salvo en un control **(7)** o un reloj **(9)** | Qué mide, ver abajo. Un dispositivo cuyo código tiene `controls` puede ir sin él, y entonces no tiene `effect`, `prompt`, tarjeta de Inicio ni pestaña |
| `bluetooth` | uno de estos | Cómo leerlo por Bluetooth |
| `manualEntry` | uno de estos | `true` (el valor predeterminado) permite escribir lecturas a mano |
| `code` | en lugar de `bluetooth` | [Código para su propio protocolo](#código-para-el-protocolo-propio-de-un-dispositivo) |
| `watch` **(9)** | no | Lo convierte en una [pulsera o un reloj](#pulseras-y-relojes) que entrega días, noches y entrenamientos |
| `effect` | sí, salvo que `marker.measurement` sea una que usan las metas o que su código dé una frecuencia cardíaca o potencia en vivo | Qué le hacen las lecturas al gasto del día |
| `ui` | sí | [Ícono, color, tarjeta de Inicio, pestaña y ajustes](#qué-agrega-un-plugin-a-las-pantallas) |
| `prompt` | con un `marker` | [Qué recibe el asistente de IA](#qué-le-cuenta-un-plugin-al-asistente-de-ia) cuando la persona lo adjunta |
| `guide` **(8)** | desde `api` 8 | [Su parte de la guía de uso](#la-guía-que-trae-un-plugin) |

**`marker`**: `key`, `name`, `unit`, `min` y `max` (las lecturas fuera de ese rango se
descartan), `normal`, `decimals` (de 0 a 3) y `measurement` **(10)**,
[el id que usan todos los plugins](#mediciones) para lo mismo. Desde `api` 10 es obligatorio.

**`effect`**:

- `kcalPerDay`: una [fórmula](#fórmulas) de las kcal que se suman al gasto de ese día.
  Puede usar `average`, `lowest`, `highest`, `latest`, `count`, `normal`,
  `weightKg` y `restingKcalPerDay`.
  También puede usar tus ajustes.
- `explanation`: una frase para la persona, que se muestra con las lecturas.
- `tests`: `readings`, `restingKcalPerDay`, `weightKg` (70 si se omite),
  `settings` y `expectKcal`.

Del ejemplo del termómetro, donde cada grado de fiebre suma un 10 % al
gasto en reposo. `feverFrom` es uno de sus ajustes:

```
"kcalPerDay": "restingKcalPerDay * clamp((average - feverFrom) * 0.10, 0, 0.40)"
```

**`bluetooth`**: para dispositivos que envían lecturas en una característica GATT.

| Campo | Significado |
| --- | --- |
| `service`, `characteristic` | 4 dígitos hexadecimales para los estándar, o el UUID completo. El dispositivo debe anunciar el servicio |
| `mode` | `notify` (predeterminado) o `indicate` |
| `fields` | Las partes de un paquete: `offset` en bytes, `type`, y `"bigEndian": true` si hace falta |
| `value` | Fórmula que convierte los campos en una lectura en la unidad del marcador |
| `accept` | Fórmula opcional. Un paquete se ignora cuando da 0, por ejemplo hasta que la lectura es estable |
| `tests` | Paquetes en `hex` y la lectura en `expect`, o `null` para un paquete que hay que ignorar |

Tipos de campo: `uint8`, `int8`, `uint16`, `int16`, `uint32`, `int32`, `float32`,
y `medfloat32` y `medfloat16` para los números FLOAT y SFLOAT de los dispositivos
de salud estándar (IEEE 11073). Un paquete demasiado corto para sus campos se ignora.

La app se conecta mientras está abierta, y guarda como máximo una lectura cada 30
segundos.

## Código para el protocolo propio de un dispositivo

Muchos dispositivos no se limitan a enviar su lectura. Quieren que los vinculen a su
manera, que les respondan preguntas, o cifran. Para esos, `code` ocupa el lugar de
`bluetooth`. Contiene un pequeño programa en JavaScript que se encarga de
la conversación y **traduce lo que averigua a datos que todos los plugins entienden**:

- `device.reading(value)`: una lectura de tu `marker`. Se guarda y cuenta
  por medio de `effect` o `marker.measurement`, y los deportes pueden aceptarla por su clave.
- `device.sensor(name, value)`: un valor en vivo de `HEART_RATE`, `POWER`, `CADENCE` o
  `SPEED`, o `STEPS` **(6)**, el total del día que lleva el dispositivo. Llega a todos los
  entrenamientos que lo usan, incluidos o de un plugin, como el de cualquier
  sensor vinculado, y se combina con los demás. Los pasos no se combinan: cuenta un solo dispositivo.
- `device.press(name)` **(7)**: un botón que hace algo en un entrenamiento: envía uno de los
  [comandos](#controles-y-acciones-de-los-deportes), como `POWER_UP`.
- `device.button(key, down)` **(12)**: uno de sus `buttons` bajó (`true`) o subió (`false`). Cada deporte decide qué hace,
  ver [Controles y acciones de los deportes](#controles-y-acciones-de-los-deportes). `device.button(key)` **(11)** es una pulsación.

```
"code": {
  "find": { "names": ["QN-Scale"], "services": ["FFF0"] },
  "characteristics": {
    "notify":  { "service": "FFF0", "characteristic": "FFF1" },
    "command": { "service": "FFF0", "characteristic": "FFF2" }
  },
  "gives": ["HEART_RATE"],
  "script": [
    "function onConnect() { device.subscribe(\"notify\"); }",
    "function onNotify(from, p) { if (p.length > 1) device.reading(p[1]); }"
  ],
  "tests": [ ... ]
}
```

| Campo | ¿Obligatorio? | Significado |
| --- | --- | --- |
| `find` | sí | Qué dispositivos se ofrecen al vincular: con uno de estos `services`, o un nombre que empiece con uno de `names`. Con `manufacturer` **(7)**, `{ "id": 2378, "startsWith": "0A" }`, también debe anunciar datos de ese fabricante que empiecen así. Eso también puede ir solo |
| `characteristics` | sí, salvo con `classic` | Las que usa el código, cada una con un nombre a tu elección |
| `classic` **(14)** | no | Solo para un [reloj](#pulseras-y-relojes) que se comunica por Bluetooth clásico en lugar de GATT: el servicio de su puerto serie, como `"1101"`. El código entonces no tiene `characteristics` ni `mtu`: se suscribe y escribe al único canal `"socket"`, y los bytes llegan en trozos de cualquier tamaño, así que el script arma sus tramas él mismo. La búsqueda encuentra estos relojes entre los dispositivos que el teléfono conoce y con la búsqueda Bluetooth del propio teléfono |
| `gives` | no | Los valores en vivo que envía con `device.sensor` |
| `controls` **(7)** | no, y se rechaza desde `api` 12 | Los [comandos](#controles-y-acciones-de-los-deportes) que sus botones envían con `device.press`: `POWER_UP`, `POWER_DOWN`, `PAUSE` **(8)** |
| `buttons` **(11)** | no | Sus botones, hasta 16: `{ "key": "Y", "label": "Y" }`. `key` (de 1 a 12 letras, dígitos, `+` o `-`) es su nombre en el código y en las uniones que guardan los deportes, `label` lo que ve la persona. `default`, uno de los comandos antiguos, es una pista para las primeras uniones de los deportes. Desde `api` 12 un control tiene `buttons` y no `controls` |
| `wrist` **(6)** | no | `true` para una pulsera o un reloj. Su frecuencia cardíaca solo cuenta mientras ninguna banda de pecho la tenga |
| `freshSeconds` **(6)** | no | Cuánto tiempo cuenta un valor en vivo, de 1 a 600, para un dispositivo que informa con menos frecuencia que cada 5 segundos |
| `mtu` | no | Para paquetes de más de 20 bytes: el más largo más 3 |
| `notifications` **(15)** | no | `true` para una [pulsera o un reloj](#pulseras-y-relojes) que muestra las notificaciones del teléfono |
| `workouts` **(16)** | no | `true` para un [reloj](#pulseras-y-relojes) que muestra los entrenamientos del teléfono y recibe toques en sus acciones |
| `app` **(16)** | no | Una app para el reloj mismo, que el script instala: `name`, `version` y `file` (base64, hasta 1 MB) |
| `script` | sí | El programa, una línea por entrada, hasta 40,000 caracteres (100,000 para un [reloj](#pulseras-y-relojes)). JavaScript sencillo con `let`, `const` y funciones flecha, sin clases ni promesas |
| `tests` | sí | Conversaciones con un dispositivo simulado |

**La app llama a estas funciones**, si el programa las tiene. Un paquete es una lista de
números de 0 a 255.

| Función | Se llama cuando |
| --- | --- |
| `onPair()` | El dispositivo se conecta por primera vez. Haz aquí la vinculación propia del dispositivo y termina con `device.paired()` |
| `onConnect()` | El dispositivo está conectado y vinculado. Obligatoria |
| `onNotify(from, packet)` | Llegó un paquete de una característica a la que te suscribiste |
| `onRead(from, packet)` | Un `device.read` tiene su respuesta |
| `onTimer()` | Se acabó el tiempo puesto con `device.timer` |
| `onAnswer(text)` | La persona respondió a `device.ask` |
| `onBonded()` | Funcionó la vinculación de Android después de `device.bond` |
| `onWanted(list)` **(6)** | Un entrenamiento empezó, cambió o terminó. `list` trae los nombres de `gives` que se necesitan ahora, como `["HEART_RATE"]`, y los de `controls` a los que el entrenamiento reacciona, y está vacía cuando no hay ninguno. Empieza y deja de medir aquí, para cuidar la batería del dispositivo |

**El programa puede llamar a:**

| Función | Qué hace |
| --- | --- |
| `device.subscribe(name, indicate)` | Recibir paquetes de una característica. `indicate` es `true` o se omite |
| `device.write(name, packet, withResponse)` | Enviar hasta 512 bytes. Omite `withResponse` para usar lo que admite el dispositivo |
| `device.read(name)` | Pedir el valor de una característica |
| `device.has(name)` | Si este dispositivo tiene la característica |
| `device.timer(ms)` | Llamar a `onTimer` una vez, en 100 a 60,000 ms. Uno nuevo reemplaza al anterior |
| `device.ask(question)` | Preguntarle a la persona, por ejemplo por el código en la pantalla del dispositivo |
| `device.bond()` | Vincular además de la forma habitual de Android |
| `device.paired()` | Funcionó la vinculación propia del dispositivo. Sigue `onConnect` |
| `device.fail(reason)` | Rendirse y mostrar el motivo, hasta que la persona toque **Intentar de nuevo** |
| `device.remember(key, text)`, `device.recall(key)` | Guardar hasta 20 textos para conexiones posteriores, como una clave. Se pierden cuando la persona olvida el dispositivo |
| `device.reading(value)`, `device.sensor(name, value)` | Entregar datos, ver arriba. Los valores fuera de los límites se descartan |
| `device.press(name)` **(7)** | Se presionó un botón, ver arriba. Llámalo una vez por pulsación |
| `device.button(key, down)` **(12)** | Uno de sus `buttons` bajó o subió, ver arriba. `device.button(key)` **(11)** es una pulsación |
| `device.now()` | Milisegundos desde 1970 |
| `device.log(text)` | Una línea en el registro del teléfono |
| `bytes.from(hex)`, `bytes.hex(packet)`, `bytes.text(text)` | Convertir entre hexadecimal, texto y paquetes |
| `bytes.random(n)` | Bytes aleatorios |
| `bytes.sha256(packet)`, `bytes.hmacSha256(key, packet)` | Hashes |
| `bytes.aesEncrypt(key, packet)`, `bytes.aesDecrypt(key, packet)` | AES sobre bloques completos de 16 bytes, cada uno por separado (ECB). Construye otros modos a partir de esto |

Las respuestas a tus ajustes están en `settings`, como `settings.unit`. Los textos
de `device.ask` y `device.fail` se pueden traducir.

**Lo que el código no puede hacer:** abrir archivos o páginas web, ver tus datos u otros
plugins, usar las funciones del teléfono ni hablar con otro dispositivo. Se ejecuta en un hilo propio. Una llamada que tarda
demasiado (nunca más de 3 segundos), pide más de 50 acciones o crea una lista o un texto de más de 100,000
elementos o caracteres se detiene, y también la conexión. La app, los demás dispositivos y un entrenamiento en curso siguen.

Una **prueba** es una conversación, paso a paso. `on` es algo que ocurre:
`pair`, `connect`, `notify`, `read`, `timer`, `answer`, `bonded` o
`wanted` **(6)**. `expect` es lo siguiente que el código debe hacer: `subscribe`, `write`, `read`, `timer`,
`reading`, `sensor`, `press`, `bond`, `ask`, `paired` o `fail`. Todo lo que hace tiene que
estar previsto, en orden.

```
{ "name": "a weigh-in", "steps": [
  { "on": "connect" },
  { "expect": "subscribe", "at": "notify" },
  { "on": "notify", "at": "notify", "hex": "10 4C" },
  { "expect": "reading", "value": 76 }
] }
```

Los pasos llevan `at` (una característica), `hex`, `text` (una respuesta, el nombre en `press`, o en `wanted` los nombres, como en
`{ "on": "wanted", "text": "HEART_RATE, STEPS" }`; sin él no se necesita nada), `value`, `metric`
y `ms` donde corresponda. Una prueba también puede tener `settings`, `buttons` **(11)** (lo que envía cada botón en lugar de su valor por defecto, `""` para nada; hasta `api` 11), `expect` `button` **(12)** con `text` (la clave) y `value` (1 baja, 0 sube), `remembered` (lo que se
guardó de antes) y `missing` (características que le faltan a este dispositivo). En las pruebas
siempre es el 1 de enero de 2026, 00:00 UTC, y los bytes aleatorios son 1, 2, 3 y así sucesivamente.

Tres ejemplos para empezar: [renpho-scale.fittrack](../../plugins/examples/renpho-scale.fittrack)
responde a las solicitudes de una báscula real,
[paired-sensor.fittrack](../../plugins/examples/paired-sensor.fittrack) vincula un sensor
inventado con un código en su pantalla, una clave y paquetes cifrados, y
[zwift-click.fittrack](../../plugins/examples/zwift-click.fittrack) convierte los botones de un control en más o menos potencia.

La app está conectada mientras está abierta. Un dispositivo que da valores en vivo (`gives`) o tiene `controls` también
sigue conectado durante un entrenamiento con la pantalla apagada.

## Pulseras y relojes

Una pulsera o un reloj hace más que enviar un número: guarda días, noches y entrenamientos, y los entrega cuando se los piden. Desde
`api` 9, un archivo puede traer uno **(9)**. Tiene un bloque `watch` y un `code` que se encarga de la conversación. No tiene `marker`,
`effect` ni `prompt`, porque lo que mide va a los registros **propios** de la app: los pasos, la frecuencia cardiaca, el sueño y los
entrenamientos con sus rutas se ven en Inicio, en **Historial**, en los mapas y en los gráficos, cuentan para las metas y le llegan al
asistente de IA como los de cualquier otra pulsera. La app dibuja su página y su tarjeta, así que `ui` no lleva `homeCard` ni `tab`, solo el
aspecto y `settings`.

```
"api": 9,
"name": "My watch",
"watch": {
  "pairing": ["Enciende el Bluetooth del reloj.", "Busca aquí y tócalo."],
  "note": "Mide por sí solo cada 10 minutos."
},
"code": {
  "find": { "names": ["MyWatch"] },
  "characteristics": {
    "in":  { "service": "FFF0", "characteristic": "FFF1" },
    "out": { "service": "FFF0", "characteristic": "FFF2" }
  },
  "gives": ["HEART_RATE"],
  "wrist": true,
  "script": [
    "function onConnect() { device.subscribe('in'); device.write('out', [1]); }",
    "function onSync(since) { device.write('out', [2]); }",
    "function onNotify(from, p) {",
    "  if (p[0] === 1) watch.ready({ model: 'My watch', battery: p[1] });",
    "  if (p[0] === 2) { watch.minutes([{ time: device.now() / 1000 - 60, steps: p[1] }]); watch.synced(); }",
    "}"
  ],
  "tests": [ ... ]
}
```

| Campo de `watch` | Necesario | Significado |
| --- | --- | --- |
| `pairing` | sí | De 1 a 8 pasos que se muestran antes de buscar: qué hacer en el dispositivo y en la app de su fabricante |
| `note` | no | Algo que conviene saber, al final de su página. Hasta 400 caracteres |

Todo lo que se dijo arriba sobre [`code`](#código-para-el-protocolo-propio-de-un-dispositivo) vale aquí también. Algunos límites son
más amplios: el programa puede tener 100,000 caracteres y una llamada puede hacer 200 cosas.

**Otras dos funciones que llama la app**

| Función | Se llama cuando |
| --- | --- |
| `onSync(since)` | Hay que copiar lo nuevo. `since` es hasta dónde llegó la última sincronización, en segundos desde 1970, y `0` la primera vez |
| `onSettings()` | La persona cambió un ajuste con el dispositivo conectado. `settings` ya tiene las respuestas nuevas |

**El programa también puede llamar**

| Función | Qué hace |
| --- | --- |
| `watch.ready({ model, software, battery })` | Nos dejó entrar. Llámala una vez por conexión; antes de eso nada cuenta. Todo lo que lleva es opcional |
| `watch.battery(percent)` | Su batería en este momento |
| `watch.news()` | Tiene algo nuevo; la app sincroniza pronto |
| `watch.progress(part)` | Cuánto lleva la sincronización, de 0 a 1 |
| `watch.synced()`, `watch.syncFailed(reason)` | Cómo terminó la sincronización. Una de las dos tiene que seguir a cada `onSync` |
| `watch.isCopied(key)`, `watch.copied(key)` | Si algo ya se copió antes, y que ahora sí, con un nombre de hasta 100 caracteres, como el de un archivo. Se guarda en las copias de seguridad |
| `watch.minutes(list)` | Mediciones por minuto, ver abajo |
| `watch.sleep(list)` | Tramos de sueño |
| `watch.day(values)` | Valores que valen para un día entero |
| `watch.workout(workout)` | Un entrenamiento con su ruta |
| `watch.fit(name, key)` | Lee uno de los `files` como archivo FIT, el que guardan muchos relojes. La app saca de él los minutos, las noches, los días y los entrenamientos, luego marca `key` como copiado y suelta el archivo |
| `files.begin(name)`, `files.add(name, packet)`, `files.size(name)` | Arman un archivo fuera del programa. Hasta 4 a la vez, 16 MB en total |
| `files.part(name, from, count)` | Hasta 65,536 bytes de él |
| `files.rows(name, from, size, most, fields, bigEndian)` | Números de filas del mismo largo, como `[[lugar, tipo], ...]` con los [tipos de campo](#plugins-de-dispositivo) de arriba. Mucho más rápido que leerlos en el programa |
| `files.inflate(name)` | Descomprime un archivo comprimido con zlib. `false` si no lo es |
| `device.reconnect(reason)` | Esta conexión no sirve: hacer otra después de un rato. Para lo que la persona no puede arreglar; si puede, usa `device.fail` |
| `device.address()`, `device.packetSize()` | Su dirección Bluetooth y cuántos bytes caben en un envío |
| `device.phone()` | `maker` y `model` del teléfono |
| `device.person()` | `heightCm`, `weightKg`, `birthYear` y `male`, para un reloj que calcula con ellos la energía o la distancia. `null` hasta que se llene el perfil corporal |
| `device.position(seconds)` | **(13)** La posición más reciente del teléfono: `lat`, `lon`, `altitude` (o `null`), `accuracy` en metros y `time` en ms. Mantiene el GPS del teléfono encendido `seconds` más, como mucho 120, para que un reloj que enciende su GPS lo encuentre antes. `null` sin permiso, con la ubicación apagada o antes de tener posición |
| `device.clock(seconds)` | `offset`: segundos que se suman a la hora universal en ese momento (ahora, si se omite); `changes`: cuándo cambia la próxima vez, o `null` |
| `bytes.encrypt(mode, key, iv, packet)`, `bytes.decrypt(mode, key, iv, packet)` | AES como `"CBC"` (con relleno PKCS), `"GCM"` (con etiqueta de 16 bytes) o `"CTR"` **(14)** (modo contador, `iv` es el primer contador) |
| `bytes.pbkdf2(text, salt, rounds)` | Una clave de 32 bytes a partir de un texto, con SHA-256 y hasta 10,000 vueltas |
| `bytes.crc16(kind, packet, start)` | Suma de verificación del tipo `"arc"` o `"xmodem"`. `start` continúa una anterior |
| `bytes.double(number)` | **(13)** 8 bytes, el más significativo primero |
| `bytes.cobs(packet)`, `bytes.uncobs(packet)` | Empaqueta un mensaje para que no tenga ningún cero (COBS), y al revés |

**Lo que entrega.** Las horas son segundos desde 1970, en hora universal. Omite todo lo que no se midió: un `0` cuenta como
medición. Salvo las horas, todo se puede omitir.

| Llamada | Recibe | Campos |
| --- | --- | --- |
| `watch.minutes` | una lista | `time` (when the minute began), `steps`, `distanceM`, `heartRate`, `restingHeartRate`, `oxygen` (%), `stress` (0 – 100), `bodyBattery` (0 – 100), `respiration` |
| `watch.sleep` | una lista | `start`, `end`, `stage`: `AWAKE`, `OUT_OF_BED`, `LIGHT`, `DEEP`, `REM`, `SLEEPING` |
| `watch.day` | uno | `time`, `restingHeartRate`, `hrv` (ms), `vo2Max` |
| `watch.workout` | uno | `start`, `end`, `sport`: `RUNNING`, `CYCLING`, `CYCLING_INDOOR`, `WALKING`, `HIKING`, `SWIMMING`, `STRENGTH`, `OTHER`; `name`, `treadmill`, `activeS`, `kcal`, `distanceM`, `steps`, `climbM`, `heartRateAvg`, `heartRateMax`, `powerAvg`, `powerMax`, `cadenceAvg`, `route`: `[time, lat, lon, m]`, `heartRate`: `[time, bpm]`, `speed`: `[time, m/s]` |

Un `name` va en inglés. Se traduce si la app lo conoce. `kcal` es lo que se gasta por encima del reposo. `speed` se puede omitir cuando hay
`route`: la app la calcula a partir de ella. El mismo minuto, noche o entrenamiento puede llegar otra vez, y un informe más nuevo
completa el anterior; en la duda, pide un poco más que solo lo nuevo.

**Cómo transcurre una conexión**

1. `onPair()` la primera vez, si existe, hasta `device.paired()`.
2. `onConnect()`, hasta `watch.ready(...)`. Un dispositivo que nunca llega ahí cuenta como no conectado, y la app lo intenta más tarde.
3. `onWanted` cuando un entrenamiento o la página abierta quiere la frecuencia cardiaca en vivo, que se envía con `device.sensor`.
4. `onSync` cuando se abre la app, después de un entrenamiento, después de `watch.news()` y cuando la persona lo pide. La app sigue
   conectada hasta que termina la sincronización. Si el programa no hace nada más durante un rato, la app la da por terminada.

**Notificaciones del teléfono (15).** Una pulsera o un reloj que puede mostrar las notificaciones del teléfono lo dice con
`"notifications": true` en su `code`. Su página tiene entonces una tarjeta **Notificaciones del teléfono**: la persona la
activa, le da a KinAttic el acceso a las notificaciones de Android y elige las apps. Mientras está activa, la app mantiene el
dispositivo conectado, también con KinAttic cerrada, y llama a:

| Función | Se llama cuando |
| --- | --- |
| `onNotification(n)` | El teléfono muestra una notificación de una de las apps elegidas, o la app la cambió (otra vez el mismo `id`) |
| `onNotificationGone(id)` | Ya no está en el teléfono: se leyó, se descartó o, en una llamada, se contestó o terminó |

`n` tiene `id` (un número que no cambia mientras exista la notificación), `app` (el nombre del paquete de la app, como
`com.whatsapp`), `appName`, `title` (a menudo quien la envía), `text`, `time` (cuándo se publicó, en segundos desde 1970) y
`kind`: `call` (alguien está llamando), `missedCall`, `alarm` (una alarma o un temporizador que suena ahora, se va al detenerlo), `message`, `email`, `event` (un recordatorio) u `other`. Los
títulos tienen hasta 200 caracteres y los textos hasta 1000. Solo los ve el dispositivo: el código no puede guardarlos ni
enviarlos a otro lugar. Nunca llegan las notificaciones de KinAttic, las permanentes (música, navegación, descargas) ni los
resúmenes silenciosos.

**Entrenamientos y una app en el reloj (16).** Un reloj que sigue los entrenamientos del teléfono lo dice con
`"workouts": true` en su `code`. Mientras corre un entrenamiento en el teléfono, de cualquier deporte, la app llama:

| Función | Se llama cuando |
| --- | --- |
| `onWorkout(w)` | El entrenamiento cambió lo que muestra, más o menos cada segundo, y `onWorkout(null)` cuando termina |
| `onInstallApp()` | La persona tocó **Instalar de nuevo la app del reloj** en la página del reloj |

`w` tiene `sport` (el id del plugin), `title`, `paused`, `seconds` (tiempo hasta ahora), `values` (hasta 12, cada uno con
`label`, `value`, `unit` y `target`, que puede ser `null`), `step` (o `null`: el paso de un entrenamiento planeado, con
`label`, `secondsLeft`, `part` de 0 a 1 y `next`) y `actions` (hasta 12 `{ id, label }`: lo que el deporte puede hacer ahora).
Los textos ya vienen en el idioma de la persona. Cuando la persona toca una de las acciones en el reloj, el script llama
`watch.act(id)`; el deporte la hace como si se hubiera pulsado un botón de control enlazado a ella, y la descarta si no
corre ningún entrenamiento de ese deporte.

Un archivo también puede traer una app para el reloj mismo, en `code.app`: `{ "name": "...", "version": 1, "file": "<base64>" }`,
de hasta 1 MB. El script la lee como el archivo `"app"` y la envía al reloj a la manera del reloj. Sube `version` con cada
cambio de la app: el script recuerda cuál tiene el reloj.

| El script también puede llamar | Qué hace |
| --- | --- |
| `watch.act(id)` | La persona tocó la acción `id` del entrenamiento en el reloj |
| `watch.app()` | `name`, `version` y `size` de la app del archivo, o `null` si no hay |
| `watch.appProgress(part)`, `watch.appInstalled(version)`, `watch.appFailed(reason)` | Cómo va el envío de la app; la página del reloj lo muestra |

**En las pruebas**, `on` también puede ser `sync` (con `value` como `since`), `settings`, `notification` (con la notificación en `data`; lo que falta se inventa) `notificationGone` (`value`: el `id`), `workout` **(16)** (lo que muestra en `data`, nada cuando termina) e `installApp`, y `expect` puede ser `act` (`text`: el id), `app` (`value`: la parte enviada o la versión instalada, `text`: por qué falló), `ready` (`text`: el modelo),
`battery` (`value`), `news`, `progress`, `synced`, `syncFailed`, `reconnect`, `copied` (`text`: la clave), `fit` (`hex`: el archivo, `text`: la clave), y
`minutes`, `sleep`, `day` o `workout` con lo que se entregó en `data`. Al menos una prueba tiene que terminar en algo que el reloj
guardó. Cuando suena un temporizador, el reloj de la prueba avanza ese tiempo. La dirección es `AA:BB:CC:DD:EE:FF`, en un paquete caben 100
bytes, el teléfono es un `Model` de `Maker`, la zona horaria es UTC y la persona es un hombre de 175 cm y 70 kg, nacido en 1986.

**Lo que el intérprete hace distinto** de un navegador, descubierto al escribir los dos ejemplos:

- Un `const` en una función o un ciclo conserva su primer valor. Usa `let` ahí.
- Los generadores (`function*`) son la forma más cómoda de escribir una conversación de muchos pasos. En ellos usa `var`: un `let`
  dentro de un bloque se pierde mientras el generador espera. Termina la instrucción después de un `yield`, porque una coma detrás
  cuenta como parte de él. `yield*` funciona, pero un error no pasa a través de él.

Dos ejemplos para empezar: [garmin-watch.fittrack](../../plugins/examples/garmin-watch.fittrack), que copia archivos FIT, y
[huawei-band.fittrack](../../plugins/examples/huawei-band.fittrack), que se vincula, cifra y entrega él mismo los minutos, las noches y
los entrenamientos. Sus fuentes, con comentarios, pruebas y un reloj simulado, están en `plugins/watches`, y
`python3 tools/build_watch_plugins.py` arma los archivos. Se basan en Gadgetbridge, por eso tienen la licencia AGPL-3.0.

## Controles y acciones de los deportes

Un control y un deporte son dos plugins que no saben nada el uno del otro. Desde `api` 12, un control solo dice qué
**botones** tiene y cuándo uno baja y sube. Cada deporte enumera sus propias **acciones**. La persona une ambos en los
ajustes de ese deporte, en **Botones del control**, así que el mismo botón puede hacer otra cosa en cada deporte.

```
controller plugin                    app                                  sport
"buttons": [...]        ->   press, long press, double press   <-   its own actions
device.button(key, down) ->  the person's link in the sport    ->   does the action, within its limits
```

**El lado del control**, en el `code` de un dispositivo:

- `buttons` **(11)** nombra sus botones, hasta 16: `{ "key": "Y", "label": "Y" }`. `default` es una pista para las primeras
  uniones de los deportes, escrita como uno de los comandos antiguos de abajo. Desde `api` 12 se rechaza `controls`.
- `device.button(key, down)` **(12)**: llámalo con `true` cuando un botón baja y con `false` cuando sube, una vez cada uno.
  Un dispositivo que no sabe cuándo sube un botón llama a `device.button(key)`: eso es una pulsación.
- La app distingue los gestos: una **pulsación**, una **pulsación larga** (600 ms presionado) y una **doble pulsación**
  (una segunda dentro de 350 ms). Un botón que solo tiene unida la pulsación actúa al bajar, sin esperar.
- `onWanted(list)` no está vacía mientras un entrenamiento escucha los botones. Mantén el dispositivo despierto entonces;
  cuando está vacía puede descansar.
- Un control puede vincular **varios dispositivos**, como dos Clicks, cada uno con el nombre que le da la persona. Cada uno
  corre su propia copia del código; en el archivo no cambia nada por eso.

**El lado del deporte.** Un deporte incluido enumera sus acciones en `controllerActions` y escucha mientras graba. Un deporte
de un archivo con `"controls": ["PAUSE"]` **(8)** en su bloque `live` tiene una acción, `pause`.

| Deporte | Sus acciones |
| --- | --- |
| Rodadas en el rodillo | `power_up`, `power_down` (según el paso de potencia de los ajustes de bici, 10 W al principio; en un entrenamiento, el FTP), `pause`, `next_step` (salta al siguiente intervalo de un entrenamiento) |
| Carreras y caminatas | `pause`, `lap`, `skip_step` |
| Rodadas al aire libre | `pause` |
| Gym | `tick_set`, `untick_set`, `reps_up`, `reps_down`, `weight_up`, `weight_down` y `rest_longer` (según los pasos de peso y de descanso de los ajustes del gym), `skip_rest`. Cambian la siguiente serie por hacer |
| Deporte de un archivo | `pause`, si lo dice en `live.controls` |

**Lo que garantiza la app**

1. Una acción solo llega mientras escucha un entrenamiento de su deporte, también con la pantalla apagada. Si no, se descarta.
2. Nunca se guarda para después, se repite ni se responde. El control no sabe qué resultó de ella.
3. El deporte decide hasta dónde llega una acción, y sus propios límites se mantienen. Es un ajuste del deporte, el mismo
   que usa su propia pantalla (como el paso de potencia de los ajustes de bici), nunca del control.
4. Un botón hace una acción por deporte. Unirlo a otra se la quita a la primera. Una acción puede tener cualquier cantidad
   de botones, de cualquier control.
5. Una unión nombra un botón de todos los dispositivos de un control, o de uno solo, cuando la persona tiene más de uno.
6. Antes de que la persona una algo, un deporte empieza con los comandos antiguos: un botón cuyo comando (su `default`, lo
   que la persona eligió en 0.1.352, o el nombre de un botón de un control antiguo) tiene una acción con el mismo id:
   `power_up`, `power_down` o `pause`.

**Archivos antiguos.** Un control de `api` 7 a 10 enumera `controls` y llama a `device.press(name)`; cada comando es entonces
un botón con ese nombre. Uno de `api` 11 llama a `device.button(key)`, que es una pulsación. Sus comandos, que los archivos
todavía pueden usar:

| Comando | Desde | Significado |
| --- | --- | --- |
| `POWER_UP` | **(7)** | Un paso más de potencia objetivo |
| `POWER_DOWN` | **(7)** | Un paso menos de potencia objetivo |
| `PAUSE` | **(8)** | Pausar el entrenamiento. Si está en pausa, seguir |

**En Kotlin**, para los plugins que vienen con la app, el contrato está en `Controllers.kt` y `Monitors.kt` de `plugin-api`:

| Interfaz | Lado | Para qué |
| --- | --- | --- |
| `DeviceRegistration.button(address, key, down)` | control | Un botón bajó, subió o (null) se presionó |
| `SourcePlugin.controllerActions` | deporte | `SportActions`: sus acciones, con ids que nunca cambian y nombres para mostrar. |
| `SensorHub.listen(owner, sport)` | deporte | Quiere sus acciones desde ahora hasta `release(owner)` |
| `SensorHub.actions` | deporte | `ActionPress`: el deporte y la acción. Actúa solo en tu propio deporte |
| `SensorHub.buttons` | app | Cada evento de botón, para **Presiónalo ahora** en los ajustes |

```
hub.listen("my-workout", "my-sport")
scope.launch { hub.actions.collect { if (it.sport == "my-sport" && it.action == CommonActions.PAUSE) togglePause() } }
```

**Una acción nueva** solo necesita un id nuevo en la lista del deporte: aparece enseguida en sus **Botones del control**,
para cualquier control.

## La guía que trae un plugin

Desde `api` 8, un plugin debe traer su propia guía de uso en `guide` **(8)**. Mientras el plugin está encendido, la app la
muestra en el último capítulo de su guía, *Guías de tus plugins*, la incluye en el contenido, la encuentra en la búsqueda y la
abre desde el **?** de la página del plugin. Así la guía de la app nunca tiene que conocer un plugin.

```
"guide": {
  "en": [
    "This plugin tracks tennis: singles, doubles or practice.",
    "",
    "## Before a match",
    "",
    "1. Put on your strap or band.",
    "2. Tap **Start** and say how you play."
  ],
  "es-419": [ "..." ],
  "de": [ "..." ]
}
```

| Regla | |
| --- | --- |
| Idiomas | `en` es obligatorio. La app toma su propio idioma y, si falta, `en` |
| Texto | Markdown, una línea de texto por elemento: párrafos, listas, tablas, citas, código, **negrita**, *cursiva*. De 80 a 20.000 caracteres por idioma |
| Títulos | `##` y `###`. La app pone encima el nombre del plugin |
| Enlaces | `https://`, un título de la misma guía (`#before-a-match`) o un documento de la app, como `calories.md` o `user-guide.md#9-asistente-de-ia` |
| Imágenes | Ninguna |

Di para qué sirve el plugin, cómo se configura, qué significan sus preguntas, ajustes y números, y qué no puede hacer.

## Fórmulas

Números, nombres, `+ - * / ( )`, y `< <= > >= == !=`, que dan 1 o 0.

| Función | Da |
| --- | --- |
| `min(a, b)`, `max(a, b)` | El menor o el mayor, de 2 a 8 valores |
| `clamp(x, low, high)` | `x`, mantenido entre los dos |
| `if(test, a, b)` | `a` cuando `test` no es 0, si no `b` |
| `and(a, b)`, `or(a, b)`, `not(a)` | 1 o 0 |
| `abs(x)`, `sqrt(x)`, `pow(x, y)`, `exp(x)`, `ln(x)` | Las matemáticas habituales |
| `bit(x, n)` | El bit `n` de `x`, donde 0 es el más bajo. Para banderas en paquetes |

Una fórmula tiene como máximo 1000 caracteres y siempre debe dar un número. Dividir
entre algo que puede ser 0 no pasa las pruebas.

## Pruebas de conformidad

Las mismas pruebas se hacen **en la app antes de cada instalación**, en tu computadora y
en la CI del proyecto para los ejemplos. Ponen a prueba el plugin con muchos pesos
corporales, duraciones, respuestas, ajustes y lecturas. Cuando las preguntas, los ajustes y los tipos de datos tienen
muchísimas combinaciones, prueban cada respuesta y una selección fija de las combinaciones, para que
el resultado sea siempre el mismo.

```
./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=path/to/my-sport.fittrack
```

Necesita JDK 17 o más reciente, sin SDK de Android. `-Pplugin` también puede ser una carpeta.

| Prueba | Pasa cuando |
| --- | --- |
| `one-plugin` | El archivo contiene un deporte o un dispositivo y nada más |
| `identity` | El `id` no es de un paquete propio de la app, y `author` y `description` están completos |
| `readable` | Todos los campos son conocidos, tienen el tipo correcto y todas las fórmulas se pueden leer |
| `guide` | Trae una [guía](#la-guía-que-trae-un-plugin) en inglés que se puede mostrar, con enlaces que llevan a algún lado. Se pide desde `api` 8 |
| `look` | Hay un ícono que se puede dibujar |
| `color-scheme` | Hay un color para el tema claro y uno para el oscuro, cada uno con un contraste de al menos 3 a 1 sobre las tarjetas de ese tema |
| `settings` | Cada ajuste tiene un nombre, límites u opciones, y un valor predeterminado permitido |
| `screens` | Los nombres de la tarjeta y la pestaña caben, también traducidos, y sus fórmulas solo usan valores que existen |
| `prompt` | Hay un nombre y una explicación para la IA, y sus números solo usan valores que existen |
| **Deportes** | |
| `sport-description` | Nombres, preguntas, opciones y valores predeterminados están completos y tienen sentido |
| `plan` | Con un bloque `plan`: explica el deporte a la IA en una línea, y sus minutos van de 5 a 600 |
| `formula-values` | La fórmula solo usa valores que existen |
| `energy-range` | Las calorías son un número de 0 a 25 MET, para 35 a 180 kg y de 1 minuto a 24 horas, con todo tipo de respuestas |
| `energy-grows` | Una hora quema algo, y más minutos o más esfuerzo nunca queman menos |
| `sport-tests` | Hay una prueba, y todas dan lo que prometen |
| `live` | Con un bloque `live`: los datos que acepta existen, y las fórmulas solo usan esos datos |
| `live-range` | Sus fórmulas en vivo siempre dan un número, y las calorías no son negativas, con y sin cada tipo de dato |
| `live-tests` | Todas las pruebas en vivo dan lo que prometen |
| **Dispositivos** | |
| `device-description` | Nombre, unidad, límites y `normal` tienen sentido, y una [medición](#mediciones) de la tabla tiene su unidad. En un reloj: hay pasos para vincularlo, y no trae tarjeta ni pestaña propias |
| `device-input` | Las lecturas pueden llegar por Bluetooth, por código o a mano |
| `packets` | Hay un paquete de prueba con una lectura, y todos los paquetes de prueba dan lo que prometen |
| `code` | El código hace exactamente lo que dicen sus conversaciones de prueba, y una de ellas termina en una lectura, un valor en vivo o una pulsación, y en un reloj, en algo que guardó |
| `code-safe` | El código no se rompe con paquetes cortados, cambiados o aleatorios |
| `goal-link` | Hay un `effect`, una `measurement` que usan las metas, o una frecuencia cardíaca o potencia en vivo, que cuentan por medio de las calorías de los entrenamientos. Un reloj siempre lo cumple |
| `effect-range` | El efecto es un número de como máximo la mitad del gasto en reposo, para cada lectura de `min` a `max` |
| `normal-is-neutral` | Una lectura `normal` no tiene efecto |
| `effect-tests` | Hay una prueba, y todas dan lo que prometen |

`checkPlugin` también muestra notas, como una traducción que falta. Las notas no impiden
que se instale un plugin. Pasar las pruebas significa que un plugin funciona y
se mantiene dentro de límites posibles, no que sus números sean correctos: di de dónde
vienen en `attribution`.

**Después de una actualización de la app**, las pruebas se repiten con cada plugin que la persona instaló. El que ya no
las pasa queda apagado hasta que un archivo o una app más nuevos las pasen, y su tarjeta en **Plugins y
contenido** dice por qué. Lo que registró se conserva.

## Límites

- El código habla Bluetooth de baja energía, y una pulsera o reloj también Bluetooth clásico (`classic`, **(14)**).
  Un dispositivo que necesita la nube de su fabricante, un cable, o Bluetooth clásico sin ser un reloj no puede ser un plugin.
- Controlar un dispositivo durante un entrenamiento, como hace la app con los rodillos inteligentes,
  todavía requiere un plugin integrado en Kotlin (`SourcePlugin` en `plugin-api`). Los botones que le
  piden algo a un entrenamiento, no: ver `controls`.
- Las fórmulas de un deporte conocen los valores actuales, no el curso de los últimos minutos. Lo que lo necesita, lo
  calcula la app: `acceleration`, `stepsPerMinute` y los totales de los resultados.
- Se sigue un deporte a la vez. Apagar su plugin o borrarlo mientras
  se sigue termina la sesión y la guarda.
- Lo que el código recuerda, como una clave, es parte del archivo de copia de seguridad de la app.
- Un plugin no puede traer pantallas con diseño propio ni cambiar las demás
  pantallas de la app.
- Un efecto es una estimación para llevar la cuenta de las calorías, no un consejo médico.

Para quienes trabajan en la app: el código está en `plugin-kit`
(`PluginFile.kt` y `PluginUi.kt` son el formato, `LiveSport.kt` el seguimiento en vivo,
`DeviceCode.kt` ejecuta el código de dispositivos, `PluginConformance.kt` tiene las pruebas). En `app`, las pantallas son `InstalledPluginScreen.kt` y `LiveSportCards.kt`,
`LiveSports.kt` sigue una sesión, `InstalledDevices.kt`, `Watch.kt` y `DeviceConversation.kt` se ocupan del Bluetooth, `WatchScreen.kt` es la página de un reloj, y `UpdateCheck.kt` repite las pruebas tras una actualización. `SensorFusion` en `shared/core` combina dispositivos, y
`MarkerEffects.kt` en `insights` suma los efectos a cada día.

La gente tiene instalados plugins hechos para una `api` anterior, y la revisión tras una actualización les aplica las mismas reglas.
Por eso, una regla nueva o más estricta solo debe valer a partir de un número de `api` nuevo; si no, apaga plugins que funcionaban.

## Plugins integrados en el código

Los plugins que vienen con la app (rodadas, carreras, gym, comida, báscula...) son módulos
de Kotlin en `plugins/`. Cada uno implementa `SourcePlugin` de `plugin-api`:

| Miembro | Para qué lo usa la app |
| --- | --- |
| `manifest` | Todo lo que la app muestra de él, ver [El manifiesto](#el-manifiesto) |
| `status` | Qué tan configurado está, para su entrada en la configuración: un estado, una línea y el botón a su página |
| `attach`, `detach` | El plugin recibe sus ajustes, los registros, los sensores y la IA |
| `ongoing` | Lo que está registrando ahora: la barra sobre las pestañas, volver a ello y no dejar que se apague mientras tanto |
| `onHostState` | Se encendió o apagó, o la app pasó al frente: empezar o dejar de buscar y sincronizar |
| `deleteSession` | Borra un entrenamiento con los archivos que tiene detrás |
| `recalculations` | Vuelve a calcular las calorías de los entrenamientos guardados cuando cambian las fórmulas |
| `addRecording` | Un dispositivo registró el mismo entrenamiento y entregó sus datos después, como `DeviceRecording`: combinarlo y calcular las calorías una sola vez. Nunca sumar los dos. Responde `Unchanged`, `StoredAgain` o `Figures` con los números nuevos del entrenamiento |
| `lacks` | De qué no tiene valores todavía un entrenamiento terminado. La app se lo pide a los dispositivos unas cuantas veces. Sin esto: la frecuencia cardíaca, cuando no hay |
| `routeOf` | La ruta del GPS: el mapa de un entrenamiento y la línea de altitud en sus gráficas |
| `promptInfo` | Lo que puede contarle al asistente de IA |
| `options` | Lo que se puede ajustar en él, para **Buscar en todos los ajustes**: el nombre de cada ajuste igual que en su página, y otras palabras para encontrarlo |
| `readings` | Valores más finos que los registros guardados, para el día que la persona abre en **Datos recopilados** |
| `dataFolders` | Las carpetas con archivos propios y cómo se lee cada tipo de archivo, para que las copias de seguridad las incluyan y una restauración los revise antes |
| `exports` | Sus entrenamientos en formatos que otras apps leen, como TCX y GPX, para cada copia de seguridad |
| `showsMiles` | Si la persona quiere una actividad en millas, cuando el plugin tiene un ajuste para eso |
| `homeNumbers` | Hasta tres números y una barra para su tarjeta de Inicio. Si falta, un deporte muestra sus últimos 7 días |
| `changes` | Todo lo que hace que `status` o `homeNumbers` respondan distinto sin un registro nuevo, como un dispositivo que se conecta |
| `lastSyncEpochMs` | Cuándo trajo por última vez datos guardados, para **Datos recopilados** |

### El manifiesto

La app no dice nada de un plugin por su cuenta. Inicio, la barra inferior, la configuración, la búsqueda y el widget se
construyen a partir de su `PluginManifest`:

| Campo | Qué es |
| --- | --- |
| `id`, `name`, `title`, `version`, `description` | Quién es. `title` es su nombre en los ajustes, si dice más que lo que registró |
| `roles` | Qué es en la app, al menos uno: `SPORT` registra entrenamientos, `SOURCE` mide o trae algo, `WEARABLE` entrega días y noches, `CONTROLLER` tiene botones para un entrenamiento, `TOOL` trabaja con lo que registraron los demás |
| `look` | El nombre de un ícono y sus colores para el tema claro y el oscuro |
| `produces`, `capabilities` | Lo que registra y lo que necesita del teléfono |
| `brings` | Lo que la persona pierde cuando está apagado |
| `collects` | Lo que llega, para la búsqueda de la configuración. Solo una herramienta puede omitirlo |
| `tab` | Su botón en la barra inferior. Los plugins que nombran la misma pestaña la comparten |
| `start` | Su botón en Inicio y en el widget |
| `usedByWorkouts` | Todos los entrenamientos lo usan, así que sigue encendido durante cualquiera |
| `reads` | Lo que puede leer de lo que registraron otros, como `DataKind`: `WORKOUTS`, `FOOD`, `BODY`, `HEART_RATE`, `DAILY_ACTIVITY`, `SLEEP`, `DEVICE_READINGS`, `GOALS`. Sus propios registros los ve siempre |

`ManifestConformance` (`plugin-kit`) lo revisa todo, con las mismas reglas de íconos y colores que para un plugin de un
archivo. `ManifestTest` la aplica a los plugins de la app, así que la compilación falla cuando falta algo. La `key` de una
pestaña y de un botón de inicio queda guardada: nunca la cambies.

Un plugin que guarda elementos que la gente puede agregar y compartir, como rutinas o alimentos, implementa también
`BringsContent` (`content`) y nombra ahí sus secciones.

### La página de un entrenamiento terminado

Pertenece a la app y es la misma para todos los deportes, integrados o instalados (`FinishedWorkout` en `app`,
`WorkoutChartsScreen.kt`): la fecha y el título con compartir y borrar, una tarjeta con los números, cómo se midieron, la
ruta, los gráficos y las zonas de frecuencia cardiaca. Todo sale del registro de la sesión y sus series, así que un deporte
tiene la página sin hacer nada. Nunca construyas otra:

- Una pestaña que lista entrenamientos terminados la abre con `LocalWorkoutCharts`, o la muestra en su propio lugar con
  `WorkoutPage` (`ui`), también para el entrenamiento que se acaba de completar (`finished = true` agrega el botón Listo).
- Lo que solo tiene este deporte, como los descansos de un entrenamiento de gimnasio o los parciales de una carrera, lo entrega
  como `WorkoutDetails`: más números, un archivo para compartir y tarjetas que siguen a los gráficos. El plugin lo entrega con
  `PluginScreens.workoutDetails`.

### Su parte de la guía del usuario

Un plugin integrado trae su propio capítulo y sus dispositivos en `guide/en.md`, `guide/es-419.md` y `guide/de.md`, en su
carpeta. Cada parte empieza con una línea que dice dónde va y en qué orden, como `<!-- chapters 10 -->`: `chapters` para un
capítulo, `devices` para una página en el capítulo **Dispositivos y datos**, `compatible` para **Dispositivos compatibles**.
Escribe los capítulos y los enlaces a ellos sin su número. `python3 tools/build_user_guide.py` arma la guía y la numera; con
`--check`, que se ejecuta en cada versión, falla cuando falta un idioma. Las imágenes están en `docs/images`.

La página de un deporte empieza en un orden que la persona puede cambiar arrastrando: tarjeta de inicio, dispositivos, semana, Favoritos, planes y entrenamientos para
elegir, y al final los terminados. Los entrenamientos son `WorkoutCard` de `:ui` (estrella en la esquina,
compartir, reproducir; un toque lo abre), los id con estrella van en `Favorites` (`:shared:core`), y las tarjetas están separadas por
`FeedSpacing`. Construye la página con `ReorderableFeed` de `:ui` en lugar de una `LazyColumn`:
`fixed {}` para el título, `card(id) {}` y `section(id) { … }` para lo demás, `sortable(…)` para una lista
que la gente pueda ordenar. El nombre de la página y los id se guardan, así que nunca los cambies. Un campo de texto en una tarjeta necesita
`Modifier.keepsLongPress()`, o mantenerlo presionado movería la tarjeta.

**Los dispositivos se registran solos, y los entrenamientos piden mediciones.** Nada más en la app nombra
una pulsera, un reloj o una báscula:

- Un plugin conectado a un dispositivo llama a `context.sensors.register(id)`. En la `DeviceRegistration`
  que recibe, `offers(metrics, precision)` dice qué pueden medir sus dispositivos, `show(devices)` cuáles
  están ahí, y `give(address, metric, value)` pasa un valor. `wanted` contiene lo que los entrenamientos
  necesitan en este momento: mide eso, y nada cuando está vacío. Para botones, consulta
  [Comandos](#controles-y-acciones-de-los-deportes).
- La precisión es `EXACT` para una banda de pecho o un medidor de potencia, `WRIST` para una pulsera o un
  reloj, y `LATE` para valores guardados que llegan minutos después. Cuenta el más preciso que tenga algo
  que decir. A un dispositivo `LATE` solo se le pide lo que ningún dispositivo `WRIST` ofrece.
- Un entrenamiento llama a `acquire(owner, wants)`. Los deportes integrados quieren `SensorHub.FOR_WORKOUTS`
  (frecuencia cardíaca, potencia, cadencia y velocidad), y un deporte de un archivo, lo que acepta. Un entrenamiento
  también puede aceptar [comandos](#controles-y-acciones-de-los-deportes) de un control.
- Una pulsera, un reloj o un anillo implementa `WearablePlugin` (`plugin-api`), y una báscula `WeighInPlugin`
  (`shared/android`). Inicio, los entrenamientos y la pestaña **Pesarse** funcionan con todo plugin que lo haga.
- Lo que un dispositivo guardó por su cuenta llega a todos los deportes por un solo camino. Su `RecordingSource` dice qué
  tiene entre dos momentos, por tipo de valor y en las unidades de `Measurements`, y qué vino con sus propios
  entrenamientos. La app hace con eso un `DeviceRecording` (valores por tipo, y la ruta) y se lo entrega con `addRecording`
  al plugin dueño del entrenamiento. En un deporte de un archivo, la app hace la parte del plugin. Ningún lado sabe quién
  es el otro.
- Un botón que lo pide en el momento llama a `context.recordings?.look(id)` y muestra `context.recordings?.message`.
- La búsqueda abre la página del plugin y resalta el ajuste. Dale al ajuste `Modifier.findable(nombre)` (los
  deslizadores, interruptores y títulos de `SettingsSheet` ya lo tienen), abre la hoja en la que está en
  `OnSettingWanted(id) { … }` y, en una página que se desplaza, llama a `ScrollToWanted(id, list)`. Todo está en `:ui`.

Todo menos `manifest`, `status`, `attach` y `detach` se puede omitir. Para agregar un plugin integrado:

1. Escribe el módulo. Los deportes con movimiento pueden basarse en `MovementTracker` (`shared/core`)
   y `MovementController` (`shared/android`), los dispositivos Bluetooth en `DeviceLink`.
2. Créalo en la lista `plugins` de `FitTrackApp.onCreate`.
3. Entrega sus pantallas: implementa `PluginScreens` (`ui`) con su pestaña, su página, su parte de los entrenamientos
   terminados y sus editores. Cada una recibe un `PluginUiHost` para lo que solo hace la app, como abrir otra página o los
   dispositivos vinculados. Solo las pocas pestañas que comparten varios plugins se arman en `shell/PluginTabs.kt`. Lo demás
   sale de su manifiesto.
4. Si lleva a cabo elementos que planea el asistente, implementa `PlanSupport` (`shared/core`, paquete
   `app.fittrack.plugin.plan`): qué decirle al asistente, cómo se completa un elemento planeado y sus botones. El `PlanHost`
   que recibe agrega el contenido propio del plan a las listas y abre pestañas. Los nombres guardados de los elementos del plan
   no cambian.
5. Escribe su parte de la guía del usuario.

### Qué mantiene separados a los plugins

- **Módulos.** Un plugin se compila con `plugin-api`, `plugin-kit`, `content`, `shared`, `insights` y `ui`, nunca con
  `app` ni con otro plugin, y ninguno de esos módulos conoce un plugin. Lo que necesita de los demás le llega por su
  `PluginContext`. `PluginIsolationTest` falla cuando esto no se cumple, o cuando un archivo más de la app nombra un plugin.
- **Código compartido.** `plugin-api` tiene el contrato. Lo que varios plugins calculan igual (la combinación de sensores,
  la composición corporal, las búsquedas gratuitas en la web, los dispositivos vinculados y las lecturas
  en vivo) está en `shared/core`. `insights` ve los plugins instalados solo a través de `InstalledPluginList` en `plugin-api`.
- **Registros.** Cada registro lleva el id del plugin como firma. La app rechaza un registro a nombre de otro plugin, y un
  plugin solo puede retirar los suyos. Un plugin ve sus propios registros y los tipos que nombra su `reads`, nada más: en su
  `PluginContext`, su estado y sus números de Inicio, sus pantallas (`PluginUiHost.records`) y su parte de los entrenamientos terminados.
- **Red.** Un plugin se conecta a internet solo por `Network.open(pluginId, url)` (`shared/core`). Solo abre direcciones web,
  nunca archivos, y solo para plugins cuyo manifiesto tiene el permiso `NETWORK`. El asistente, que lleva los datos de la persona
  y las claves de IA, solo puede llegar a los proveedores de IA. `PluginIsolationTest` rechaza las conexiones propias de un plugin.
- **Archivos y ajustes.** Cada plugin tiene carpetas y ajustes propios. La app solo sabe lo que contienen
  por medio de `dataFolders`. Un plugin llega a ellos solo por `PluginFiles` (`shared/android`): `folder` tiene que ser una
  de sus `dataFolders`, y `cache`, `exports`, `settings` y `secrets` son suyos. Nunca abre él mismo `filesDir`, `cacheDir`
  ni `getSharedPreferences`.
- **Permisos.** `manifest.capabilities` nombra todo lo que su código usa del teléfono, como Bluetooth, la ubicación, la red
  o Health Connect. `PluginIsolationTest` compara las dos cosas.
- **Fallas.** Cuando falla una llamada de la tabla de arriba, la app lo anota en el registro del teléfono y sigue sin la respuesta
  (`PluginHost.kt`). Un plugin cuyo `attach` falla queda apagado hasta que se vuelve a abrir la app: su página no se abre,
  y **Configuración › Plugins** dice que no pudo iniciarse. Los demás plugins y todos los registros no se ven afectados. `PluginHostTest`
  abre todas las páginas quitando cada plugin por turno. Las tareas en segundo plano corren en `pluginScope(id, context)`
  (`shared/android`), nunca en un `CoroutineScope` propio: cuando una falla, la app detiene solo ese plugin, como después de
  un `attach` fallido.

Esto tiene un límite: los plugins integrados corren en el mismo proceso de la app, así que un error en una pantalla
de un plugin todavía puede cerrarla. Los plugins instalados no tienen ninguna de las dos. Son fórmulas, y código que se ejecuta encerrado: `DeviceCodeTest`
lista todo lo que un script puede llamar, así que una nueva salida hay que agregarla a propósito. Antes de instalar uno, su página
indica qué recibe. No se carga código de fuera de la app (`PluginIsolationTest`).

La app nombra plugins a propósito en unos pocos lugares, que figuran en `PluginIsolationTest`: donde se crean y se
describen (`FitTrackApp.kt`, `BuiltInPlugins.kt`, `SourceStatus.kt`), donde sus páginas se ponen en las pestañas, en la pestaña **Ciclismo**,
donde se juntan las rodadas en rodillo y al aire libre, el próximo entrenamiento de Inicio y los paquetes de contenido. El enlace del
asistente con los plugins (`PlannerBridge.kt`) solo nombra al asistente: los demás plugins le responden por medio de `PlanSupport`.

### Páginas y datos

Su página de **Datos recopilados** sale por sí sola de los registros que guarda. Dos cosas son
opcionales: `synced` en su estado da la hora de la última sincronización, y
`SourcePlugin.readings(fromMs, toMs)` entrega valores más finos que los registros guardados
(las pulseras y los relojes lo hacen con la frecuencia cardíaca por minuto), para el día que abre la persona.

Sus pantallas toman cada color de `FitColors` o de un `ColorPair` al dibujar, nunca de un
valor guardado al inicio, para que sigan el tema. `HeroCard` es para degradados profundos, con texto
blanco en ambos temas.

Configuración, Vincular un dispositivo, Tarjetas de Inicio, la barra de pestañas y el asistente leen esa lista, así que
no hay que cambiar ninguna pantalla. Las listas, los números y los textos que una persona quiera cambiar van
en un [paquete de contenido](content-packs.md), no en el código.
