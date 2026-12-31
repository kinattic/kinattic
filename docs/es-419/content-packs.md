# Paquetes de contenido y archivos `.fittrack`

Todo lo que la app ofrece para entrenar, comer o registrar viene de **paquetes de
contenido**: archivos JSON sencillos con entrenamientos, ejercicios, alimentos y demás.
El mismo formato se usa en estos lugares:

| Dónde | Qué |
| --- | --- |
| [`external-packs/`](../../external-packs) | El contenido predeterminado: ejercicios, alimentos, rodadas, carreras, planes de carrera, actividades, reglas de entrenamiento, modelos de IA y fuentes de entrenamientos. La app trae estos archivos y los instala en el primer inicio, sin internet. Desde ese momento son tuyos: puedes cambiarlos, apagarlos o borrarlos. |
| [`content/packs/`](../../content/packs) | Los paquetes de idioma español y alemán, los únicos paquetes que son parte de la app. |
| **Agregar desde un archivo .fittrack** (Plugins) | Paquetes que hiciste tú u otra persona. |
| Los botones de **compartir** de la app | Un entrenamiento, una rutina, una carrera, un plan, un ejercicio o un alimento, con todo lo que necesita. |

Un archivo `.fittrack` es un paquete: JSON en UTF-8, de 5 MB como máximo. No se instala nada
de internet; los paquetes estándar nuevos llegan con las actualizaciones de la app.

Un ejemplo completo para probar: [Back and triceps.fittrack](../examples/Back%20and%20triceps.fittrack).
Los idiomas nuevos de la app llegan igual, como paquetes de idioma: consulta [`languages`](#languages).

Los plugins que agregan un deporte o un dispositivo de medición usan el mismo envoltorio, con una
sección `sports` o `devices`, y se revisan antes de instalarse. Consulta la
[guía de plugins](plugin-api.md).

## Los archivos predeterminados

Nada de este contenido está en el código de la app. Cada archivo de abajo se instala en el primer
inicio como si lo hubieras agregado tú:

| Archivo | Contenido |
| --- | --- |
| `standard/exercises-standard.json` | 560 ejercicios de gym con instrucciones paso a paso |
| `standard/foods-common.json` | 78 alimentos |
| `standard/rides-starter.json` | 4 entrenamientos de bici |
| `standard/rides-short.json` | 5 entrenamientos de bici de 30 minutos o menos |
| `standard/runs-standard.json` | 11 carreras |
| `standard/run-plans-standard.json` | 2 planes de carrera (5 km, 10 km) |
| `standard/activities-standard.json` | 16 actividades para registrar a mano |
| `standard/training-rules-standard.json` | Cómo se miden las carreras y las rodadas, las cinco zonas de frecuencia cardiaca y las distancias de las que se guardan récords |
| `standard/ai-planner-standard.json` | Los modelos de IA con sus precios y las solicitudes de ejemplo de la pestaña Asistente |
| `standard/workout-sources-standard.json` | Las colecciones gratuitas de GitHub donde busca la búsqueda de entrenamientos |
| `standard/food-sources-standard.json` | Las bases de datos gratuitas donde busca la búsqueda de alimentos |
| `standard/exercise-sources-standard.json` | Las bases de datos gratuitas donde busca la búsqueda de ejercicios |

`language-es-419.json` y `language-de.json` tienen todas las frases de la app en español
latinoamericano y alemán. Son paquetes de idioma como cualquier otro (consulta
[`languages`](#languages)): vienen encendidos y se pueden apagar, pero no borrar. El inglés es el
único idioma en el código.

## Cambiar el contenido predeterminado

Todo se hace en **Plugins › Administrar**.

| Quieres | Haz esto |
| --- | --- |
| Agregar tus propios ejercicios, alimentos, entrenamientos... | Escribe un archivo con su propia `id` y solo tus elementos, y agrégalo. Queda junto a los archivos predeterminados. Empieza con [My exercises.fittrack](../examples/My%20exercises.fittrack). |
| Cambiar un archivo predeterminado | Compártelo desde su tarjeta y guárdalo, edita el texto y agrégalo otra vez. Conserva su `id`. La `version` puede quedar igual o subir, no bajar. |
| Quitar un elemento de una lista | Bórralo en la lista o quítalo del archivo. |
| Ocultar un archivo completo | Apágalo. |
| Quitar un archivo | Bórralo con el bote de basura. |
| Recuperar el original | **Restaurar**, en **Contenido original**, al final de la página. Ahí están los archivos predeterminados que borraste o reemplazaste. |

- **Las actualizaciones de la app** traen versiones nuevas de los archivos predeterminados. Nunca
  reemplazan un archivo que cambiaste ni traen de vuelta uno que borraste.
- **Las rutinas, los planes y el historial siguen funcionando.** Lo que usa un ejercicio que
  cambiaste o borraste lo sigue encontrando. Para eso, conserva la `id` de un elemento cuando lo
  cambies.
- **Las copias de seguridad** guardan cada archivo como lo tienes: cambiado, apagado o borrado. Al
  restaurar recuperas exactamente eso.

## Agregar ejercicios con un archivo

Este es un archivo completo. Cópialo, cambia los elementos, guárdalo con la terminación
`.fittrack` (o `.json`) y ábrelo con **Agregar desde un archivo .fittrack**:

```
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-exercises",
  "version": 1,
  "name": "My exercises",
  "content": {
    "exercises": [
      {
        "id": "my-towel-row",
        "name": "Towel Row",
        "muscle": "BACK",
        "equipment": "BODYWEIGHT",
        "kind": "BODYWEIGHT_REPS",
        "met": 3.8,
        "steps": [
          "Loop a towel around a sturdy post and lean back.",
          "Pull your chest to the post.",
          "Lower yourself slowly."
        ]
      }
    ]
  }
}
```

Para agregar más después, alarga la lista, sube `version` a 2 y agrega el archivo otra vez. Los
campos están en [`exercises`](#exercises). Los alimentos, las rodadas, las carreras y el resto
funcionan igual, con el nombre de su propia sección.

## El archivo

```
{
  "format": "fittrack-pack",
  "formatVersion": 1,
  "id": "my-pack",
  "version": 1,
  "name": "My pack",
  "description": "What is in it.",
  "author": "Who made it",
  "license": "", "licenseUrl": "", "attribution": "",
  "content": { "foods": [ ... ], "rideWorkouts": [ ... ] },
  "translations": { "es-419": { "My pack": "Mi paquete" }, "de": { "My pack": "Mein Paket" } }
}
```

| Campo | Necesario | Significado |
| --- | --- | --- |
| `format`, `formatVersion` | sí | Siempre `fittrack-pack` y `1`. Un archivo con un número mayor se rechaza, con el aviso de actualizar primero la app. |
| `id` | sí | Minúsculas, números, `.`, `-`, `_`; 80 caracteres como máximo. Dos archivos con la misma id son versiones del mismo paquete. |
| `version` | no (1) | Número entero. Uno mayor reemplaza el paquete instalado, uno menor se rechaza. |
| `name` | sí | Se muestra en la app. |
| `description`, `author` | no | Se muestran antes de agregarlo y en la lista de paquetes. |
| `license`, `licenseUrl`, `attribution` | no | Para contenido tomado de otro lugar. Se copian a cada archivo compartido desde el paquete cuando `license` tiene un valor. |
| `content` | sí | Nombre de la sección y su lista de elementos, ver abajo. |
| `translations` | no | Por idioma (`es-419`, `de` o un idioma que agregue el paquete), texto en inglés y su traducción, para cualquier texto del paquete. |

Los campos y las secciones desconocidos se ignoran, y un elemento que la app no puede leer se
omite, así que un archivo más nuevo muestra de todos modos lo que entiende una app más vieja.

**Reglas que mantienen intactos los datos de la gente**

- Nunca cambies ni reutilices la `id` de un elemento cuando el paquete ya se publicó. Las rutinas,
  los planes y el historial apuntan a ella.
- Para cambiar un paquete, sube su `version`.
- Los textos, como los nombres, se escriben en inglés, y los otros idiomas van en `translations`.
  Lo que no está traducido se muestra como está escrito.

## Secciones

Cada ejemplo es un elemento de la lista.

### `rideWorkouts`

Un entrenamiento de rodillo es solo una descripción en JSON de sus intervalos: un nombre, la duración total y una
lista de fases, cada una con el segundo en que empieza y su potencia objetivo.

```json
{
  "id": "tempo-20",
  "training_name": "Tempo 20",
  "description": "A short tempo block.",
  "duration": 1200,
  "phases": [
    { "start": 0, "ftp_ratio": 0.5, "notes": "Warm up" },
    { "start": 300, "ftp_ratio": 0.85 },
    { "start": 900, "ftp_ratio": 0.5 }
  ]
}
```

`duration` y `start` son segundos; `start` cuenta desde el principio y tiene que ir en aumento.
`ftp_ratio` es el objetivo como parte del FTP (0 a 10; 0.85 = 85 %).

### `runWorkouts`

```json
{
  "id": "four-times-1k",
  "name": "4 x 1 km",
  "description": "Fast kilometres with jogging in between.",
  "category": "Intervals",
  "steps": [
    { "kind": "WARMUP", "effort": "EASY", "durationS": 600 },
    { "kind": "RUN", "effort": "INTERVAL", "distanceM": 1000 },
    { "kind": "RECOVER", "effort": "RECOVERY", "durationS": 120 },
    { "kind": "COOLDOWN", "effort": "EASY", "durationS": 300 }
  ]
}
```

- `kind`: `WARMUP`, `RUN`, `RECOVER`, `WALK`, `COOLDOWN`.
- `effort`: `EASY`, `STEADY`, `TEMPO`, `THRESHOLD`, `INTERVAL`, `REPS`,
  `RECOVERY`, `WALK`. La app lo convierte en tu propio ritmo.
- Un paso termina después de `durationS` segundos o `distanceM` metros; cada paso necesita uno de
  los dos.

### `runPlans`

```json
{
  "id": "two-week-start",
  "name": "Two week start",
  "description": "Two easy runs a week.",
  "level": "Beginner",
  "weeks": [
    [
      { "id": "two-week-start-w1d1", "name": "Week 1 · Run 1", "category": "Plan", "steps": [{ "kind": "RUN", "effort": "EASY", "durationS": 1200 }] }
    ],
    [
      { "id": "two-week-start-w2d1", "name": "Week 2 · Run 1", "category": "Plan", "steps": [{ "kind": "RUN", "effort": "EASY", "durationS": 1500 }] }
    ]
  ]
}
```

`weeks` es una lista de semanas, y cada una es una lista de carreras como en `runWorkouts`. Cada
carrera necesita su propia id: con ella se guarda el avance. Como máximo 104 semanas de 14
carreras; una lista vacía es una semana de descanso. `level` es opcional; `Beginner`,
`Intermediate` y `Advanced` se muestran en el idioma de la app.

### `exercises`

```json
{
  "id": "band-pulldown-straight-arm",
  "name": "Straight-arm Band Pulldown",
  "muscle": "BACK",
  "equipment": "BAND",
  "kind": "BODYWEIGHT_REPS",
  "met": 3.5,
  "steps": ["Fix a band above head height.", "Pull your hands down to your thighs with straight arms."]
}
```

- `muscle`: `CHEST`, `BACK`, `SHOULDERS`, `BICEPS`, `TRICEPS`, `FOREARMS`,
  `CORE`, `QUADS`, `HAMSTRINGS`, `GLUTES`, `CALVES`, `LOWER_BACK`, `TRAPS`, `NECK`,
  `OBLIQUES`, `ABDUCTORS`, `ADDUCTORS`, `FULL_BODY`, `CARDIO`.
- `equipment`: `BARBELL`, `DUMBBELL`, `KETTLEBELL`, `MACHINE`, `CABLE`,
  `BAND`, `PLATE`, `SUSPENSION`, `MEDICINE_BALL`, `EXERCISE_BALL`, `BODYWEIGHT`,
  `CARDIO_MACHINE`, `MACE`, `OTHER`.
- `kind`: qué guarda una serie. `WEIGHT_REPS`, `BODYWEIGHT_REPS` (el peso añadido es opcional) o
  `DURATION`.
- `met`: el esfuerzo para estimar las calorías, de 1 a 25. Opcional.
- `secondary`: una lista de los músculos que también trabaja, con los mismos nombres que en `muscle`. Opcional.
- `keywords`: una lista de otros nombres con los que la búsqueda lo encuentra. Se pueden traducir. Opcional.
- `steps`: las instrucciones, un texto por paso. Opcional.

### `routines`

```json
{
  "id": "pull-day",
  "name": "Pull day",
  "notes": "Leave 1 to 2 reps in reserve.",
  "exercises": [
    { "exerciseId": "bent_over_row_bb", "restSeconds": 120, "sets": [{ "reps": 8, "weightKg": 40 }, { "reps": 8 }] },
    { "exerciseId": "pull_up", "restSeconds": 90, "sets": [{ "reps": 6 }] }
  ]
}
```

`exerciseId` es una id de los ejercicios estándar o de `exercises` en el mismo archivo. Una serie
tiene `reps` o `durationS` (segundos), y `weightKg` si quieres sugerir un peso.

### `foods`

```json
{ "id": "my.lentil-soup", "name": "Lentil soup", "category": "Meals", "kcal": 72, "proteinG": 4.6, "carbsG": 10.2, "fatG": 1.3, "servingG": 300, "servingLabel": "1 bowl (300 g)" }
```

`kcal`, `proteinG`, `carbsG` y `fatG` son por cada 100 g. `servingG` es la porción habitual.

### `activities`

```json
{ "name": "Padel", "countsAs": "OTHER", "met": 6 }
```

Lo que ofrece **Registrar actividad** en Inicio. Se identifica por `name`, no hay id.
`countsAs`: `RUNNING`, `CYCLING`, `WALKING`, `STRENGTH`, `SWIMMING`, `HIKING`,
`OTHER`. `met` es el esfuerzo a ritmo moderado, mayor que 1 y hasta 25.

### `plans`

```json
{
  "id": "easy-start",
  "title": "Easy start",
  "summary": "One ride and one strength day.",
  "horizon": "THREE_DAYS",
  "days": [
    { "day": 1, "focus": "Ride", "items": [{ "type": "ride", "title": "Easy spin", "durationMin": 30, "phases": [{ "minutes": 30, "ftpPercent": 60 }] }] },
    { "day": 3, "focus": "Strength", "items": [
      { "type": "strength", "title": "Pull", "exercises": [{ "exerciseId": "pull_up", "name": "Pull-up", "sets": 3, "reps": 6, "restSeconds": 90 }] },
      { "type": "meal", "title": "Dinner", "meal": "dinner", "foods": [{ "foodId": "builtin.chicken_breast", "name": "Chicken breast", "grams": 150 }] }
    ] }
  ],
  "tips": ["Drink enough."]
}
```

`type` es `ride`, `run`, `strength`, `sport`, `cardio`, `meal`, `rest` o `note`. `horizon` es
`TODAY`, `THREE_DAYS`, `WEEK`, `TWO_WEEKS` o `MONTH`. El día 1 es el día en que se agrega el
archivo.

En lugar de escribir completo un entrenamiento o una comida, un elemento puede apuntar a uno con
`"ref": "<id>"`: un elemento de `rideWorkouts`, `runWorkouts`, `routines` o `meals` del mismo
archivo o de los paquetes que ya agregaste. Un plan compartido pone en el mismo archivo los
entrenamientos y las comidas que usa y apunta a ellos así, de modo que al agregar el archivo
también aparecen en las pestañas Ciclismo, Correr, Gym y Comida.

En un `sport`, `ref` es el `id` de un [plugin de deporte](plugin-api.md#poner-un-deporte-en-los-planes) instalado, `effort` es
`LIGHT`, `MODERATE` o `HARD`, e `inputs` son respuestas a sus preguntas, como `{ "met": "doubles" }`.

### `meals`

```json
{ "id": "my.chicken-rice", "name": "Chicken and rice", "meal": "lunch", "day": 1, "foods": [{ "foodId": "builtin.chicken_breast", "grams": 150 }, { "name": "Cooked rice", "grams": 200, "kcal": 260, "proteinG": 5.4, "carbsG": 56, "fatG": 0.6 }] }
```

Una comida que puedes registrar con un toque en la pestaña Comida, o con "Registrar como comido"
en un plan. `meal` es `breakfast`, `lunch`, `dinner` o `snack`; `day` (opcional) es el día del plan
al que pertenece. Cada alimento tiene `grams` (hasta 5000) y una `foodId` (alimentos estándar o
`foods` en el mismo archivo) o sus propias `kcal` para esa cantidad, con `proteinG`, `carbsG` y
`fatG` si se conocen. Los alimentos que no tienen ninguna de las dos se omiten.

### `trackingRules`

```json
{ "id": "run", "name": "Run", "maxAccuracyM": 25, "maxSpeedMps": 11, "pauseBelowMps": 0.6, "resumeAboveMps": 1.2, "pauseAfterS": 8, "climbStepM": 3, "splitUnits": 0.5 }
```

Cómo se miden las actividades con GPS. Hay un elemento para correr (`run`), uno para caminatas
(`walk`) y uno para rodadas al aire libre (`ride`); el tuyo reemplaza al que tiene la misma `id`.

| Campo | Significado |
| --- | --- |
| `maxAccuracyM` | Las posiciones GPS menos precisas que esta cantidad de metros no cuentan (5 a 200) |
| `maxSpeedMps` | Más rápido que esto, en metros por segundo, es un salto del GPS (1 a 100) |
| `pauseBelowMps`, `pauseAfterS` | Pausa automática: más lento que esto durante esa cantidad de segundos |
| `resumeAboveMps` | La pausa automática termina por encima de esta velocidad |
| `climbStepM` | El desnivel cuenta en escalones de esta cantidad de metros (0.5 a 50) |
| `splitUnits` | Kilómetros, o millas, en un parcial (0.1 a 100) |

Un cambio cuenta a partir de la siguiente actividad.

### `heartRateZones`

```json
{ "id": "threshold", "name": "Threshold", "fromPercent": 85, "color": "#FFC145" }
```

Una zona empieza en `fromPercent` de tu frecuencia cardiaca más alta y termina donde empieza la
siguiente. Tus propias zonas **reemplazan** las cinco de la app, así que ponlas todas en un solo
archivo, en la cantidad que quieras.

### `recordDistances`

```json
{ "id": "15k", "name": "15K", "meters": 15000 }
```

Una distancia de carrera de la que se guardan récords personales, desde 50 m. Se busca en las
carreras que registres a partir de ese momento.

### `aiModels`

```json
{ "id": "claude-sonnet-5-5", "provider": "ANTHROPIC", "label": "Claude Sonnet 5.5", "inputPerMTok": 2.0, "outputPerMTok": 10.0 }
```

Un modelo que puedes elegir en los ajustes de IA. `provider` es `ANTHROPIC`, `OPENAI`,
`GEMINI` u `OPENROUTER`, e `id` es el nombre que el propio proveedor le da al modelo. Los precios
son dólares estadounidenses por millón de tokens: con ellos se calcula tu límite de gasto.
`"default": true` marca el que se usa hasta que elijas otro. A dónde van las solicitudes no se
puede cambiar con un archivo, así que ningún archivo compartido puede mandar tu clave a otro lado.

### `planIdeas`

```json
{ "id": "race", "text": "Get me ready for a 10K in two weeks", "horizon": "TWO_WEEKS" }
```

Una solicitud de ejemplo en la pestaña Asistente. `horizon` dice con cuánta anticipación planear, con
los mismos valores que en [`plans`](#plans).

### `workoutSources`

```json
{ "id": "our-club", "name": "Our club", "owner": "our-club", "repository": "zwift-workouts", "sport": "BIKE" }
```

Un repositorio público de GitHub con archivos `.zwo` de Zwift para la búsqueda gratuita de
entrenamientos. `sport` es `BIKE` o `RUN`; omítelo si el repositorio tiene de los dos. `"startsOff": true` lo deja
apagado hasta que la persona lo active, por ejemplo para un repositorio que no indica licencia.

### `foodSources`

```json
{ "id": "my-foods", "name": "My food list", "kind": "FILE", "address": "https://example.org/my-foods.fittrack" }
```

Un lugar donde busca la búsqueda gratuita de alimentos. `address` empieza con `https://`. `kind` dice cómo se le pregunta:

| `kind` | `address` |
| --- | --- |
| `OPEN_FOOD_FACTS` | Un sitio de Open Food Facts, como `https://world.openfoodfacts.org` |
| `USDA` | USDA FoodData Central, `https://api.nal.usda.gov/fdc/v1`, o un servidor que responda igual |
| `FILE` | Un archivo `.fittrack` con [`foods`](#foods) |

La clave de una fuente se pone en la app y nunca forma parte de un archivo.

### `exerciseSources`

```json
{ "id": "my-server", "name": "My wger", "kind": "WGER", "address": "https://wger.example.org" }
```

Un lugar donde busca la búsqueda gratuita de ejercicios, escrito como [`foodSources`](#foodsources).

| `kind` | `address` |
| --- | --- |
| `LIST` | Un archivo `.fittrack` con [`exercises`](#exercises), o una lista en el formato de la Free Exercise DB |
| `WGER` | Un servidor wger, como `https://wger.de` |

### `languages`

```json
{
  "format": "fittrack-pack", "formatVersion": 1,
  "id": "language-fr", "version": 1, "name": "Français",
  "description": "KinAttic in French.", "author": "Your name",
  "content": { "languages": [ { "id": "fr", "name": "Français", "englishName": "French" } ] },
  "translations": { "fr": { "Settings": "Réglages", "Your week": "Votre semaine", "{0} sets": "{0} séries" } }
}
```

Un **paquete de idioma** agrega un idioma a la app. A diferencia de las otras secciones, este
ejemplo es un archivo completo, porque las frases están en `translations`. Cada elemento nombra un
idioma; sus frases son `translations[<id>]`, frase en inglés y su traducción, con el inglés escrito
exactamente como aparece en la app.

| Campo | Necesario | Significado |
| --- | --- | --- |
| `id` | sí | Etiqueta del idioma: `fr`, `pt-BR`, `zh-Hant`. `en` es el idioma de origen y no se puede reemplazar. |
| `name` | sí | El nombre en el propio idioma, como lo muestra el selector de idioma. 40 caracteres como máximo. |
| `englishName` | no | El nombre en inglés ("French"). La pestaña Asistente le pide a la IA que responda en ese idioma. |
| `locale` | no | La región para fechas y números cuando es distinta de `id`, por ejemplo `fr-CA`. |
| `docs` | no | La ayuda de la app en este idioma: nombre del documento en inglés que reemplaza (`user-guide.md`, `quick-start.md`, `calories.md`, `content-packs.md`, `plugin-api.md`) y su texto en Markdown. |

- **Las frases que un paquete omite** se muestran en inglés. Un paquete para otra variedad de un
  idioma instalado (`es-ES`, `de-AT`) recurre primero a ese idioma (español latinoamericano,
  alemán). Una traducción vacía cuenta como omitida, así que un paquete a medias está bien.
- **El español y el alemán** son `content/packs/language-es-419.json` y
  `language-de.json`, como referencia y como modelo. Un archivo con la misma `id` y una `version`
  mayor los actualiza. Contienen todas las frases que muestra la app, e `I18nCatalogTest` falla
  cuando una frase del código falta en alguno de los dos, así que una frase nueva en la app necesita
  ahí su español y su alemán (después ejecuta `python3 tools/build_content_catalog.py`).
- Las frases con `{0}`, `{1}` tienen que conservar los mismos marcadores; ahí van los números o los
  nombres. Los patrones de fecha como `EEEE, d MMMM` también se pueden traducir (patrones de
  `DateTimeFormatter` de Java).
- Las mismas `translations` traducen también los textos de otros paquetes (nombres de ejercicios,
  pasos, alimentos), porque también son frases en inglés.
- **Antes de instalar**, la app revisa el archivo (las mismas comprobaciones se hacen con
  `./gradlew -PjvmOnly=true :plugin-kit:checkPlugin -Pplugin=<archivo>`): una etiqueta válida y
  única; un nombre; al menos una frase traducida; cada `{0}` conservado; un `author`, una
  `description` y una id propia (o la id del paquete español o alemán, para actualizarlo);
  documentos con nombres `.md` sencillos y algo de texto. La vista previa muestra cuántas frases de
  la app cubre y si trae la guía de uso. Un archivo que no pasa se rechaza con los motivos.
- **La ayuda en la app** (Configuración › Ayuda) muestra los `docs` de un paquete cuando la app está
  en su idioma, en lugar de los documentos en inglés. Un documento que el paquete omite se muestra
  en inglés, y una variedad sin el suyo (`es-ES`) usa el de su idioma (español latinoamericano). Los
  documentos de un paquete más nuevo reemplazan los del paquete que actualiza, así que un paquete de
  idioma puede reemplazar la guía incluida en español o alemán. Los enlaces entre los documentos
  funcionan como en inglés; los destinos son los títulos traducidos
  (`user-guide.md#16-cómo-funcionan-los-plugins`). Las imágenes son las capturas de la app en
  ese idioma cuando existen; si no, las que están en inglés.
- Los documentos en español y alemán se escriben en `docs/es-419/` y `docs/de/` (con sus capturas en
  `images/`), y `python3 tools/build_content_catalog.py` los copia a los dos paquetes; `--check`
  falla cuando un paquete ya no coincide con ellos. Su `user-guide.md` se arma con las partes de `app/guide/` y
  `plugins/<plugin>/guide/` mediante `python3 tools/build_user_guide.py`.
- **En el teléfono**, un paquete de idioma aparece con los demás paquetes en Configuración › Plugins
  y contenido, donde se puede apagar o borrar (los paquetes español y alemán de la app se pueden
  apagar). Su idioma aparece de inmediato en Configuración › Idioma; al elegirlo, la app se
  reinicia. Si se quita el paquete del idioma elegido, la app vuelve al idioma del teléfono en el
  siguiente inicio.

**Cómo hacer uno.** `tools/make_language_pack.py` escribe un archivo con todas las frases de la app
(tomadas de los paquetes español y alemán) y una traducción vacía para llenar, y pone al día un
paquete existente después de una actualización de la app (las frases nuevas se agregan vacías, las
traducidas se conservan):

```
python3 tools/make_language_pack.py --tag fr --name "Français" --english-name French --author "Your name" --out fr.fittrack
python3 tools/make_language_pack.py --update fr.fittrack --out fr.fittrack
python3 tools/make_language_pack.py --update fr.fittrack --docs my-fr-docs/ --out fr.fittrack
```

`--docs` pone en el paquete cada archivo `.md` de una carpeta (traducciones de los documentos de
`docs/`, con los mismos nombres de archivo); `--update` conserva los documentos que el paquete ya
tiene.

Un ejemplo parcial para probar: [portugues-brasil.fittrack](../examples/portugues-brasil.fittrack)
(portugués de Brasil para la barra inferior y las pestañas Inicio y Ciclismo; el resto se muestra en inglés).

## Planes de IA

La pestaña Asistente envía con cada solicitud una versión corta de estos formatos
(`plugins/planner/core/src/main/resources/app/fittrack/planner/plan-formats.md`, solo las partes de
los plugins encendidos). La IA responde con
`{"plan": {...}, "content": {"rideWorkouts": [...], "meals": [...], ...}}`: los elementos del plan
apuntan al contenido con `ref`. La app cambia esas id a `ai-<plan>-<id>` para que dos planes nunca
choquen. Después puedes agregar los entrenamientos a tus listas de una vez ("Agregar todo a mis
listas") y registrar las comidas de inmediato.

## Qué contiene un archivo compartido

- El elemento, más tus propios ejercicios y alimentos que usa.
- Para el contenido de un paquete con licencia: autor, licencia y fuente.
- Las rutinas incluyen los **pesos y las repeticiones** guardados en ellas.
- Los planes no incluyen la solicitud que escribiste, las fechas, el modelo de IA ni el costo.
- Tu nombre, tu historial, tus datos corporales y tus ajustes nunca están en el archivo.

Lo que haces tú recibe una id calculada a partir de su contenido (`s-…`). Compartir dos veces el
mismo entrenamiento da el mismo archivo, y uno cambiado llega como un elemento nuevo en lugar de
sobrescribir algo.

## En el teléfono

Tus propios alimentos, rutinas, ejercicios, entrenamientos y tu historial se guardan exactamente
como antes, en sus propios archivos. Los paquetes solo agregan a las listas:

- `files/content/state.json`: qué paquetes están apagados, qué elementos se quitaron, qué archivos
  predeterminados ya se instalaron y qué archivos son tu propia versión
- `files/content/packs/<id>.json`: cada archivo instalado, tanto los predeterminados como los que
  agregaste, y las rodadas, carreras y planes de entrenamiento que hiciste en los editores de los
  ajustes de bici y de carrera (un paquete cada uno, id `my-ride-<número>`, `my-run-<número>` o
  `my-plan-<número>`; `version` sube con cada edición)

Las copias de seguridad incluyen las dos cosas y anotan `id`, `version` y `formatVersion` de cada
paquete. Al restaurar, cada paquete se revisa otra vez: uno que esta versión de la app no puede leer,
o que no pasa las comprobaciones, se omite y se nombra en el informe. Un archivo predeterminado del
que la app tiene una versión más nueva se actualiza, a menos que sea tu propia versión. Una copia de
antes de los paquetes de contenido se restaura como siempre, con todos los archivos predeterminados
instalados. Las rutinas y los planes que usan un paquete apagado, o un elemento quitado de una
lista, lo siguen encontrando.

## Cambiar los archivos predeterminados en el repositorio

1. Edita o agrega `external-packs/standard/<id>.json` (el nombre del archivo es la id). Sube
   `version` cuando cambie un archivo ya publicado, o los teléfonos no lo tomarán. Nunca renombres
   ni reutilices la `id` de un elemento: las rutinas y el historial se refieren a ella.
2. Agrega español y alemán en `translations`.
3. Ejecuta `python3 tools/build_content_catalog.py`, que revisa los archivos y escribe
   `content/catalog.json`, la lista desde la que instala la app.
4. Ejecuta `./gradlew :content:test`.

El contenido hecho por otras personas va en su propia carpeta de `external-packs/`, con el paquete,
su licencia y un aviso sobre la fuente. Llena los campos de licencia del paquete; el resto es igual.
La lista de ejercicios se comparó con la
[Free Exercise DB](https://github.com/yuhonas/free-exercise-db), de dominio público, para encontrar
huecos; las instrucciones se escribieron para KinAttic.
