# Cómo se calculan las calorías

Todas las cifras de calorías de ejercicio en KinAttic, para cada tipo de actividad: qué
se mide, qué fórmula se usa, qué supone la app y de qué estudio sale. Cuando un número
es decisión propia de la app y no de un estudio, esta página lo dice.

Los resultados son estimaciones, no consejo médico. Para una sola persona y un solo
entrenamiento pueden estar bastante lejos de la realidad. Sirven más para comparar tus
propias semanas que para decidir hasta la última caloría qué comer.

**Contenido:** [En resumen](#en-resumen) · [Calorías activas](#calorías-activas-y-met) ·
[Tus datos](#qué-datos-tuyos-usa-la-app) · [Frecuencia cardiaca](#calorías-a-partir-de-la-frecuencia-cardiaca) ·
[Gym](#entrenamientos-de-gym) · [Ejercicios de gym y MET](#ejercicios-de-gym-y-su-met) ·
[Rodillo](#rodadas-en-rodillo) · [Al aire libre](#rodadas-al-aire-libre) ·
[Carreras](#carreras-y-cinta) · [A mano](#actividades-registradas-a-mano) ·
[Plugins de deporte](#deportes-de-plugins) · [Pulsera](#entrenamientos-de-una-pulsera-o-un-reloj) ·
[El día completo](#el-día-completo) · [Límites conocidos](#límites-conocidos) ·
[Estudios](#estudios-y-fuentes)

## En resumen

La app usa los mejores datos que tiene una actividad, en este orden:

| Actividad | 1.ª opción | 2.ª opción | Si no |
| --- | --- | --- | --- |
| Entrenamiento de gym | Frecuencia cardiaca, en el tiempo que cubre | | Intensidad del ejercicio (MET), peso y tiempo |
| Rodada en rodillo | Potencia | Frecuencia cardiaca | Sin calorías activas |
| Rodada al aire libre | Medidor de potencia | Frecuencia cardiaca | Velocidad, subida y peso |
| Carrera o cinta | Frecuencia cardiaca | | Velocidad, subida y peso |
| Registrada a mano | Las calorías que escribes | La frecuencia cardiaca de una pulsera | MET, esfuerzo, peso y tiempo |
| Plugin de deporte | La fórmula del plugin, muchas veces primero la frecuencia cardiaca | | Muchas veces MET |
| Pulsera o reloj | Las calorías activas que informa | Su frecuencia cardiaca promedio | No cuenta |

Cada entrenamiento recibe **una** sola cifra. Cuando una banda, una pulsera y el teléfono lo registraron juntos,
primero se combinan sus datos y las calorías se calculan una vez a partir del resultado, nunca se suman.

La frecuencia cardiaca solo se usa si llenaste el [perfil corporal](user-guide.md#metas-y-cuerpo),
porque la fórmula necesita tu sexo, edad y estatura además de tu peso.

## Calorías activas y MET

Tu cuerpo gasta energía todo el día, también en reposo. La app cuenta eso aparte
([el día completo](#el-día-completo)), así que un entrenamiento solo recibe las calorías
**por encima del reposo**, llamadas **calorías activas**:

```
kcal activas = kcal totales durante la actividad - kcal en reposo en el mismo tiempo
```

Un **MET** dice cuántas veces más que el reposo cuesta una actividad. 1 MET es estar
sentado tranquilo: se toma como 3,5 ml de oxígeno por kg por minuto, o cerca de 1 kcal
por kg de peso corporal por hora [1]. Entonces:

```
kcal totales = MET x peso (kg) x horas
kcal activas = (MET - 1) x peso (kg) x horas
```

Los valores MET vienen del Compendio de Actividades Físicas [1] [2], una lista de gastos
de energía medidos. Sus autores aclaran que no da una cifra exacta para una persona.

## Qué datos tuyos usa la app

| Dato | De dónde sale | Si falta |
| --- | --- | --- |
| Peso | Tu pesaje más reciente, de cualquier fuente. Un entrenamiento de gym usa el peso al empezar | 75 kg en el gym (o su ajuste) y en rodadas al aire libre; 70 kg en carreras, rodadas en rodillo (o el ajuste de Ciclismo) y actividades registradas a mano. |
| Sexo, año de nacimiento, estatura | Comida › Metas y cuerpo › Perfil corporal | Sin calorías por frecuencia cardiaca y sin gasto en reposo |
| Frecuencia cardiaca en reposo | La más reciente de una pulsera o un reloj | 60 lpm |

Las carreras, las rodadas al aire libre y los entrenamientos de la pulsera también necesitan
un pesaje para usar la frecuencia cardiaca.

El **gasto en reposo** es la ecuación de Mifflin-St Jeor [3], hecha con mediciones de 498
adultos sanos:

```
hombres: kcal por día = 10 x kg + 6,25 x cm - 5 x edad + 5
mujeres: kcal por día = 10 x kg + 6,25 x cm - 5 x edad - 161
```

Los ejemplos de esta página usan un hombre de 80 kg, 180 cm y 35 años con 60 lpm en
reposo. Su gasto en reposo es de 1.755 kcal al día, o 1,22 kcal por minuto.

## Calorías a partir de la frecuencia cardiaca

Todas las actividades comparten este cálculo.

**1. Durante el ejercicio**, la ecuación de Keytel y otros [4], hecha con 115 personas que
se ejercitan con regularidad. La app usa la versión que no necesita tu VO2máx:

```
hombres: kJ por min = -55,0969 + 0,6309 x lpm + 0,1988 x kg + 0,2017 x edad
mujeres: kJ por min = -20,4022 + 0,4472 x lpm - 0,1263 x kg + 0,0740 x edad
kcal por min = kJ por min / 4,184
```

**2. Con frecuencias bajas** la ecuación no sirve, porque se midió durante el ejercicio.
Se usa a partir del 30 % de tu frecuencia cardiaca de reserva, y como mínimo desde 90 lpm.
Por debajo, el gasto baja en línea recta hasta llegar a tu gasto en reposo a tu frecuencia
en reposo. Esta parte es decisión propia de la app.

```
frecuencia máxima = 208 - 0,7 x edad                            [5]
empieza en        = reposo + 0,30 x (máxima - reposo), mínimo 90 lpm
```

**3. Las calorías activas** son ese valor menos tu gasto en reposo. Para la persona del
ejemplo, la ecuación empieza a 97 lpm:

| Frecuencia cardiaca | Kcal totales por minuto | Kcal activas por minuto | Kcal activas por hora |
| --- | --- | --- | --- |
| 60 | 1,2 | 0,0 | 0 |
| 90 | 5,9 | 4,6 | 279 |
| 120 | 10,4 | 9,2 | 552 |
| 140 | 13,4 | 12,2 | 733 |
| 160 | 16,4 | 15,2 | 914 |

**Cómo se suman las lecturas.** Cada lectura cuenta hasta la siguiente. Si la siguiente
llega más de 10 segundos después, ese hueco cuenta como "sin cubrir" en vez de adivinar.
Los sensores vinculados se guardan una vez cada 5 segundos y las rodadas en rodillo una vez por
segundo. Con dos bandas la app usa el promedio si difieren menos de 10 %; si no, la que
esté más cerca del valor anterior. Con tres o más, la del medio.

**Con una pulsera.** Una banda siente cada latido, así que una pulsera solo cuenta donde ninguna banda informó
nada. Nunca se promedian las dos. Las pulseras guardan un valor cada pocos segundos o hasta una vez por minuto. Dos
valores separados por 90 segundos o menos se unen con una línea recta, lo cual encaja porque el gasto también
sube en línea recta con la frecuencia cardiaca. Un silencio más largo queda "sin cubrir". Los
90 segundos son decisión propia de la app.

**Qué tan buena es.** La ecuación explicó el 73 % de las diferencias entre personas en el
estudio. El calor, el café, el estrés, el cansancio y algunos medicamentos cambian tu
frecuencia cardiaca sin cambiar lo que gastas.

## Entrenamientos de gym

### Sin frecuencia cardiaca

1. Cada ejercicio tiene un MET ([lista más abajo](#ejercicios-de-gym-y-su-met)). Estos
   valores describen un entrenamiento normal, **con el descanso entre series incluido**.
2. Cada serie marcada toma **3 minutos** del entrenamiento a su MET: la serie más su
   descanso. Una serie por tiempo, como una plancha o la máquina de remo, toma su duración más 1 minuto.
3. El tiempo que ninguna serie toma (pausas largas, preparar el equipo) cuenta como estar
   de pie tranquilo, 1,3 MET.
4. Si el entrenamiento dura menos que la suma de todas las series, cada una recibe la misma
   proporción de su tiempo.
5. Se resta el gasto en reposo (1 MET durante todo el entrenamiento).

```
kcal totales = kg x (suma de MET x horas tomadas + 1,3 x horas libres)
kcal activas = kcal totales - kg x horas de todo el entrenamiento
```

**Descansos más cortos.** Las mismas series cuestan casi la misma energía cuando descansas
menos, así que cada minuto debe contar más. En Haltom y otros [6], 16 series con 20 segundos
de descanso tomaron 13 minutos y 242 kcal, y con 60 segundos, 23 minutos y 277 kcal, con una hora de
recuperación incluida: 57 % del tiempo, 87 % de la energía. Farinatti y Castinheiras Neto [7] no
encontraron diferencia en la energía total entre 1 y 3 minutos de descanso. Por eso, cuando una serie
con su descanso toma menos de 150 segundos, la app sube su MET:

```
MET usado = 1 + (MET - 1) x (segundos por serie / 150) ^ -0,75
```

Así, las calorías activas de una serie solo bajan con la raíz cuarta de su tiempo. Los
segundos por serie nunca cuentan como menos de 60, y el MET nunca se sube por encima de 7,5
(entrenamiento en circuito intenso [1]). Los estudios dan la dirección; la curva exacta, los 150
segundos y los límites son decisión propia de la app. Las series por tiempo no cambian.

**Ejemplo.** 15 series, 80 kg: 3 de press de banca (6,0), 6 de remo y press militar (5,0),
6 de curl y elevaciones laterales (3,5).

| Duración | Segundos por serie | Calorías activas |
| --- | --- | --- |
| 60 min | 180, y 15 min de pie | **222 kcal** |
| 45 min | 180 | **216 kcal** |
| 35 min | 140 | **177 kcal** |
| 20 min | 80 | **146 kcal** |

**Qué no cambia la estimación:** el peso que levantas, el número de repeticiones y los
calentamientos que no registras. Se guardan para ver tu progreso. El tiempo corre desde el
inicio hasta el final; no hay pausa.

### Con frecuencia cardiaca

Cuando una banda o una pulsera cubrió al menos 1 minuto, se usa la
[frecuencia cardiaca](#calorías-a-partir-de-la-frecuencia-cardiaca) en el tiempo que cubrió y la
estimación por MET en el resto:

```
kcal activas = kcal por frecuencia + kcal por MET x parte del entrenamiento sin cubrir
```

La frecuencia cardiaca sube más que el consumo de oxígeno cuando haces fuerza contra un
peso, así que puede dar de más al levantar pesado. Un estudio de ocho ejercicios ligeros (12 a 24 % de
la repetición máxima) encontró que las estimaciones por frecuencia cardiaca fallaban cerca de 0,4 kcal por
minuto en promedio [8]; no probó series pesadas ni la ecuación de esta app.

## Ejercicios de gym y su MET

Cada ejercicio lleva su propio MET en el paquete de ejercicios (`exercises-standard.json`). La lista
muestra los valores en uso y qué ejercicios los tienen. Los ejercicios que se agreguen después pueden no
aparecer aquí, pero se calculan igual.

Las kcal por minuto son calorías activas para 80 kg, contando los minutos que toma una serie, con el
descanso incluido. Para otro peso, multiplica por tus kg y divide entre 80.

- **MET 2,3** (1,7 kcal/min): Extensión de cuello con banda; Isométrico de cuello lateral; Isométrico de cuello, adelante y atrás. *Estiramiento (02101) [1], por semejanza.*
- **MET 2,8** (2,4 kcal/min): Abducción de cadera sentado con banda, Agarre de pinza con discos, Almeja con banda, Ángel de nieve invertido, Apretón de aductores con pelota, Arm bar con pesa rusa, Bird dog (perro de caza), Colgado pasivo, Cuello en máquina, Dead bug (bicho muerto), Dominadas escapulares, Elevación de cadera en escalón, Elevación de talón a una pierna, Elevación de talones sin peso, Elevación de talones sostenida, Elevación de tibial, Elevación en plano escapular, Elevación en Y boca abajo, Elevación en Y en polea, Elevación interna de pierna acostado, Elevación lateral de pierna acostado, Extensión de cuello acostado, Extensión de cuello con arnés, Extensión de pantorrilla con banda, Extensión lumbar en pelota de ejercicio, Flexión de cuello acostado, Frog pump (puente de rana), Hidrante (apertura de cadera), Hollow hold (posición hueca), Lagartija escapular, Patada de burro, Patada de glúteo con banda, Pinza de mano, Plancha, Plancha inversa, Plancha lateral, Press cubano, Pronación y supinación con mancuerna, Rotación externa acostado de lado, Rotación externa con banda, Rotación externa en polea, Rotación interna con banda, Rotación interna en polea, Sentadilla en pared, Separación de banda, Superman, Tibial anterior con banda, Toques de talón. *Calistenia suave, que nombra la plancha (02024) [1]. Los demás por parecido.*
- **MET 3,5** (3,3 kcal/min): Abdominal en polea, Abducción de cadera, Abducción de cadera de pie con banda, Abducción de cadera en polea, Aducción de cadera con banda, Aducción de cadera en polea, Aductores en máquina, Aperturas con mancuernas, Aperturas en polea de abajo hacia arriba, Aperturas inclinadas con mancuernas, Aperturas inclinadas en polea, Aperturas inversas con banda, Aperturas posteriores, Aperturas posteriores en polea, Buenos días con banda, Buenos días sentado, Caminata monstruo con banda, Cruce de poleas, Cruce en polea a un brazo, Crunch en máquina, Crunch inverso en polea, Curl alto en polea, Curl araña, Curl con banda, Curl con barra, Curl con barra EZ, Curl con barra EZ en agarre cerrado, Curl con mancuernas, Curl con pesa rusa, Curl concentrado, Curl de bíceps en máquina, Curl de muñeca, Curl de muñeca con barra, Curl de muñeca en polea, Curl de muñeca inverso, Curl de muñeca inverso con barra, Curl de muñeca por detrás con barra, Curl de pierna con banda, Curl de pierna con mancuerna, Curl de pierna de pie en máquina, Curl de pierna de pie en polea, Curl en polea, Curl en polea por detrás del cuerpo, Curl femoral, Curl femoral sentado, Curl inclinado con mancuernas, Curl inverso, Curl inverso con barra EZ, Curl inverso con disco, Curl inverso con mancuernas, Curl inverso en polea, Curl martillo, Curl martillo con banda, Curl martillo con cuerda en polea, Curl martillo cruzado, Curl martillo inclinado, Curl predicador, Curl predicador con mancuerna, Curl predicador en máquina, Curl predicador en polea, Curl Zottman, Drag curl (curl arrastrado), Elevación de rodilla en polea, Elevación de talón a una pierna con mancuerna, Elevación de talones con barra, Elevación de talones de pie, Elevación de talones de pie en máquina, Elevación de talones en máquina Smith, Elevación de talones en polea, Elevación de talones en prensa, Elevación de talones sentado, Elevación de talones sentado con barra, Elevación de talones tipo burro en máquina, Elevación frontal con banda, Elevación frontal con disco, Elevación frontal en polea, Elevación lateral con banda, Elevación lateral en máquina, Elevación lateral en polea, Elevaciones frontales, Elevaciones laterales, Encogimientos con banda, Encogimientos con barra, Encogimientos con barra hexagonal, Encogimientos con barra por detrás, Encogimientos con barra sobre la cabeza, Encogimientos con mancuernas, Encogimientos con pesas rusas, Encogimientos en máquina, Encogimientos en máquina Smith, Encogimientos en polea, Encogimientos inclinados con mancuernas, Extensión de pierna con banda, Extensión de piernas, Extensión de tríceps a un brazo en polea, Extensión de tríceps a un brazo sobre la cabeza, Extensión de tríceps acostado con mancuernas, Extensión de tríceps acostado en polea, Extensión de tríceps con agarre inverso, Extensión de tríceps con banda, Extensión de tríceps con barra en V, Extensión de tríceps con cuerda, Extensión de tríceps con pesa rusa, Extensión de tríceps en máquina, Extensión de tríceps en polea, Extensión de tríceps sobre la cabeza, Extensión de tríceps sobre la cabeza con banda, Extensión de tríceps sobre la cabeza con barra EZ, Extensión de tríceps sobre la cabeza en polea, Extensión de una pierna, Extensión lumbar en máquina, Face pull, Face pull con banda, Flexión lateral con mancuerna, Flexión lateral en polea, Fondos en máquina, Halo con disco, Halo con pesa rusa, Hip thrust con mancuerna, Jalón al pecho, Jalón al pecho a un brazo, Jalón al pecho con agarre ancho, Jalón al pecho con agarre cerrado, Jalón al pecho supino, Jalón con banda, Jalón con brazos rectos, Leñador ascendente en polea, Leñador con banda, Leñador en polea, Pájaros sentado con mancuernas, Pasos laterales con banda, Patada de glúteo en máquina, Patada de glúteo en polea, Patada de glúteo flexionada en polea, Patada de tríceps con mancuerna, Patada de tríceps en polea, Pec deck, Pec deck inverso, Peso muerto con banda, Press Arnold, Press con pesa rusa invertida, Press de hombro a un brazo, Press de hombros con banda, Press de hombros con mancuernas, Press de hombros en máquina, Press de hombros en polea, Press de pecho con banda, Press de pecho de pie en polea, Press de pecho en máquina, Press declinado en máquina, Press inclinado en máquina, Press Pallof, Press Pallof con banda, Press Svend con disco, Press Tate, Puente de glúteos con banda, Pull-through en polea, Pullover con mancuerna, Pullover con pesa rusa, Pullover en máquina, Remo a una mano con mancuerna, Remo al mentón, Remo al mentón con banda, Remo al mentón con mancuernas, Remo al mentón en polea, Remo alto de rodillas en polea, Remo alto en máquina, Remo con codos abiertos en banco inclinado, Remo con pecho apoyado y mancuernas, Remo con pesa rusa, Remo en polea a un brazo, Remo en T con apoyo en el pecho, Remo para deltoides posterior con cuerda, Remo sentado con agarre ancho, Remo sentado con banda, Remo sentado en máquina, Remo sentado en polea, Rodillo de muñeca, Rompecráneos, Rotación de tronco en máquina, Rotación de tronco en polea, Volante con disco. *Entrenamiento de fuerza, varios ejercicios, 8 a 15 repeticiones (02054) [1].*
- **MET 3,8** (3,7 kcal/min): Abdominal completo, Abdominal corto, Abdominales en banco declinado, Aperturas en suspensión, Apoyo en anillas, Caminata de isquiotibiales, Círculos en plancha sobre pelota, Crunch con rodillas al pecho, Crunch de bicicleta, Crunch en pelota de ejercicio, Crunch inverso, Crunch oblicuo, Curl de bíceps en suspensión, Curl de pierna deslizante, Curl de pierna en suspensión, Curl femoral con pelota, Curl nórdico, Dominada asistida con banda, Dominadas asistidas, Dominadas negativas, Elevación de piernas acostado, Elevación de piernas colgado, Elevación de rodillas colgado, Elevación de rodillas en paralelas, Elevación en Y en suspensión, Elevación oblicua de rodillas colgado, Empuje de cadera a una pierna, Extensión de espalda, Extensión de tríceps con peso corporal, Extensión de tríceps en suspensión, Flexión de pecho, Flexión diamante, Flexión pica, Flexiones abiertas, Flexiones con rodillas apoyadas, Flexiones declinadas, Flexiones inclinadas, Fondos en banco, Giro con disco, Giro ruso, Giro ruso con balón medicinal, Giro ruso con mancuerna, Giro ruso con pesa rusa, Glute-ham raise (elevación femoral), Hiperextensión inversa, L-sit, Lagartija con banda, Limpiaparabrisas acostado, Molino con pesa rusa, Oruga, Parada de manos en la pared, Pase de pelota de manos a pies, Patadas de aleteo, Pesa rusa alrededor del cuerpo, Plancha arrastrando la pesa rusa, Plancha con toques de hombro, Plancha Copenhague, Plancha de oso, Plancha en pelota de ejercicio, Plancha lateral con bajada de cadera, Plancha lateral en estrella, Plancha subiendo y bajando, Puente de glúteos, Puente de glúteos a una pierna, Puente de glúteos en pelota de ejercicio, Remo en suspensión, Remo invertido, Rodillas al pecho en pelota de ejercicio, Rodillas al pecho en suspensión, Rotación landmine, Rueda abdominal, Rueda abdominal con barra, Sentadilla con banda, Sentadilla con peso corporal, Sentadilla cosaca, Sentadilla dividida, Sentadilla dividida en suspensión, Sentadilla en pared con pelota, Sentadilla sissy, Subida al cajón sin peso, Suspensión con toalla, Tijeras abdominales, V-up (abdominal en V), Zancada cruzada, Zancada hacia atrás sin peso, Zancada lateral, Zancada sin peso. *Calistenia moderada: flexiones, abdominales, zancadas (02022) [1].*
- **MET 5,0** (5,3 kcal/min): Bicicleta reclinada, Buenos días, Caminata con barra hexagonal, Caminata con pesas rusas en rack, Caminata con peso sobre la cabeza, Caminata con saco de arena, Caminata con una pesa (maleta), Caminata de cangrejo, Caminata de pato, Caminata del granjero con pesas rusas, Elíptica, Empuje de cadera en máquina Smith, Figura 8 con pesa rusa, Hip thrust, Hip thrust en máquina, JM press, Levantamiento turco, Paseo del granjero, Paso sobre el cajón, Peso muerto a una pierna con pesa rusa, Peso muerto con mancuernas, Peso muerto con pesa rusa, Peso muerto con piernas rígidas, Peso muerto maleta con pesa rusa, Peso muerto rumano, Peso muerto rumano a una pierna, Peso muerto rumano con mancuernas, Peso muerto rumano en máquina Smith, Peso muerto rumano en polea, Prensa a una pierna, Prensa de piernas, Prensa de piernas con pies abiertos, Prensa de piernas con pies juntos, Press alterno con pesas rusas, Press apretado con mancuernas, Press con agarre cerrado en máquina Smith, Press con dos pesas rusas, Press con mancuernas en agarre neutro, Press con pesa rusa, Press de banca a un brazo con mancuerna, Press de banca con agarre cerrado, Press de banca con mancuernas, Press de banca en máquina Smith, Press de hombros en máquina Smith, Press declinado con mancuernas, Press en el suelo con barra, Press en el suelo con mancuernas, Press en el suelo con pesa rusa, Press inclinado con mancuernas, Press inclinado en máquina Smith, Press landmine, Press militar, Press militar sentado con barra, Press Z, Puente de glúteos con barra, Remo a una mano con barra landmine, Remo con barra en supinación, Remo con trineo, Remo en máquina Smith, Remo en T, Remo foca, Remo gorila con pesas rusas, Remo inclinado con barra, Remo inclinado con dos mancuernas, Remo Meadows, Remo Pendlay, Remo renegado, Remo renegado con pesas rusas, Sentadilla a una pierna asistida, Sentadilla abrazando un saco de arena, Sentadilla búlgara, Sentadilla con cinturón, Sentadilla con mancuernas, Sentadilla con pesa rusa sobre la cabeza, Sentadilla dividida con barra, Sentadilla dividida con pesa rusa, Sentadilla dividida en máquina Smith, Sentadilla en máquina Smith, Sentadilla en polea, Sentadilla frontal con dos pesas rusas, Sentadilla frontal con mancuernas, Sentadilla goblet, Sentadilla goblet con pesa rusa, Sentadilla hack en máquina, Sentadilla landmine, Sentadilla péndulo en máquina, Sentadilla sumo, Sentadilla sumo con pesa rusa, Subida al cajón, Subida al cajón con barra, Subida al cajón con pesa rusa, Subida lateral al cajón con mancuernas, Zancada con mancuernas, Zancada con pesa rusa, Zancada cruzada con mancuernas, Zancada hacia atrás, Zancada hacia atrás con landmine, Zancada lateral con mancuernas, Zancada lateral con pesa rusa, Zancada pasando la pesa rusa, Zancadas caminando. *Sentadillas y peso muerto (02052) [1]. La elíptica tiene su propia entrada (02048) [2]. Los press, remos, zancadas y caminatas con carga por parecido.*
- **MET 5,3** (5,7 kcal/min): Caminata inclinada en cinta. *Subir cuestas con 1 a 5 % de pendiente (17034) [1].*
- **MET 5,8** (6,4 kcal/min): Boxeo de sombra. *Una estimación propia de la app.*
- **MET 6,0** (6,7 kcal/min): Arrancada colgante, Arrancada con barra, Arrancada con mancuerna, Cargada colgante, Cargada con dos pesas rusas, Cargada con mancuernas, Cargada con pesa rusa, Cargada de potencia, Cargada desde el suelo con pesa rusa, Cargada y press, Cargada y press con landmine, Cargada y press con mancuernas, Cargada y press con pesa rusa, Envión (clean and jerk), Envión con pesa rusa, Envión con tijera, Envión de potencia, Jalón alto sumo con pesa rusa, Peso muerto, Peso muerto con agarre de arrancada, Peso muerto con barra hexagonal, Peso muerto con déficit, Peso muerto Jefferson, Peso muerto sumo, Press con tronco, Press de banca, Press de banca con agarre ancho, Press de banca declinado, Press de banca inclinado, Push press (press con impulso), Push press con mancuernas, Push press con pesa rusa, Rack pull (peso muerto parcial), Sentadilla al cajón, Sentadilla con barra sobre la cabeza, Sentadilla con pausa, Sentadilla frontal, Sentadilla hack con barra, Sentadilla trasera, Sentadilla y press con balón medicinal, Sentadilla Zercher, Thruster con barra, Thruster con mancuernas, Thruster con pesas rusas, Tirón alto con barra, Zancada con barra, Zancada hacia atrás con barra. *Pesas intensas, powerlifting o culturismo (02050) [1].*
- **MET 6,8** (7,7 kcal/min): Bicicleta estática. *Bici estática a 101 a 125 vatios (01224) [1].*
- **MET 7,5** (8,7 kcal/min): Arrastre de trineo hacia atrás, Azote de balón medicinal, Azote lateral con balón medicinal, Bandera de dragón, Burpee, Caminata con yugo, Caminata de oso, Caminata en la pared, Carga de piedra atlas, Cuerdas de batalla, Devil's press (burpee con mancuernas), Disco del suelo sobre la cabeza, Dominada comando, Dominada con toalla, Dominada en L, Dominadas, Dominadas con agarre abierto, Dominadas con agarre neutro, Dominadas supinas, Empuje de trineo, Escaladores, Escalera de agilidad, Fallout en suspensión, Flexiones con palmada, Flexiones de arquero, Flexiones en parada de manos, Fondos de tríceps en paralelas, Fondos en anillas, Fondos para pecho, Golpe de mazo a la llanta, Lagartija a un brazo, Lagartija con balón medicinal, Lagartija con pies en la pelota, Lagartija en anillas, Lagartija en suspensión, Lagartija en T, Lagartija hindú, Lagartija pseudo planche, Lagartija Spiderman, Lanzamiento de balón a la pared, Lanzamiento hacia atrás con balón medicinal, Lanzamiento rotacional con balón medicinal, Limpiaparabrisas colgado, Man maker (flexión, remo y press), Máquina de esquí (SkiErg), Máquina de remo, Muscle-up, Pase de pecho con balón medicinal, Pica en pelota de ejercicio, Pica en suspensión, Pies a la barra, Plancha con saltos, Rodillas al pecho en el lugar, Saco de arena al hombro, Salto al cajón, Salto con rodillas al pecho, Salto de estrella, Salto de longitud sin carrera, Salto de rana, Salto en profundidad, Saltos de patinador, Saltos de tijera, Saltos laterales, Sentadilla a una pierna con pesa rusa, Sentadilla camarón, Sentadilla con salto, Sentadilla pistola, Squat thrust (burpee sin salto), Swing con mancuerna, Talones a los glúteos, Trepar la cuerda, Trote en el lugar, Volteo de neumático, Zancadas con salto. *Calistenia intensa (02020) y máquina de remo a 100 a 149 vatios (02072) [1]. Los saltos, el trineo, el neumático y trepar la cuerda por parecido. También la máquina de esquí: el Compendio da 10,5 en una entrada de doble bastón lento a moderado (02082).*
- **MET 8,0** (9,3 kcal/min): Bicicleta de aire. *Bici estática a 126 a 150 vatios (01228) [1].*
- **MET 9,3** (11,1 kcal/min): Carrera de ida y vuelta, Carrera en cinta, Escaladora. *Escaladora (02065) y correr a 9,7 km/h (12050) [1]. Los demás, por semejanza.*
- **MET 9,8** (11,7 kcal/min): Arrancada con pesa rusa, Cargada y envión con pesas rusas, Carrera en caminadora curva, Jalón alto con pesa rusa, Swing alterno con pesa rusa, Swing con dos pesas rusas, Swing con pesa rusa, Swing con pesa rusa a una mano, Swing con pesa rusa sobre la cabeza. *Swings con kettlebell (02058) [1]. Los demás, por semejanza.*
- **MET 11,8** (14,4 kcal/min): Saltar la cuerda, Saltos dobles con cuerda. *Saltar la cuerda, 100 a 120 saltos por minuto (15551) [1]. Los demás, por semejanza.*

Qué ejercicio corresponde a qué entrada del Compendio es criterio propio de la app, porque el
Compendio tiene pocos ejercicios sueltos.

**Tus propios ejercicios** reciben 7,5 si el grupo muscular es cardio, 3,8 si son repeticiones con
peso corporal, 2,8 si son de abdomen por tiempo y 3,5 en los demás casos. Un ejercicio creado con
IA toma el MET que la IA saca del Compendio, si está entre 1,5 y 16. Uno encontrado en las
bases de datos gratuitas también puede recibir 2,3 (estiramientos), 5,0 (ejercicios compuestos de piernas, espalda
o cuerpo completo), 6,0 (powerlifting, halterofilia, strongman), 7,5 (pliometría) o 9,8 (ejercicios
compuestos con kettlebell). Un ejercicio que agregaste conserva el MET que recibió entonces.

## Rodadas en rodillo

**Con potencia** (del rodillo o de un medidor). El trabajo que pones en los pedales se
mide una vez por segundo:

```
trabajo en kJ = suma de vatios, segundo a segundo / 1000
kcal activas  = trabajo en kJ - kcal en reposo del tiempo rodado
```

Por qué 1 kJ de trabajo cuenta como 1 kcal: cerca del 24 % de la energía que gastas llega a
los pedales (eficiencia bruta) y 1 kcal son 4,184 kJ, así que 1 / 0,24 / 4,184 = 0,996. El 24 % es
una cifra redonda común y más bien alta: los estudios midieron de 18,4 a 21,4 % a 150 vatios [9] y 21,1 %
en triatletas de élite [10]. Con 20 % gastarías en total cerca de 20 % más de lo que muestra la app.

**Ejemplo.** Una hora a 150 vatios son 540 kJ. Menos 73 kcal de gasto en reposo: **467 kcal**.

**Sin potencia** se usa la frecuencia cardiaca de una banda o pulsera si cubrió al menos 1 minuto.
En una rodada con potencia, la pulsera solo agrega su frecuencia cardiaca; las calorías se quedan. Aquí el tiempo sin
cubrir no suma nada. Sin perfil corporal no se resta el gasto en reposo en una rodada con potencia,
así que la cifra queda un poco alta. Las pausas no cuentan. Las calorías de un archivo TCX exportado
son las totales, no las activas.

## Rodadas al aire libre

1. **Medidor de potencia**, si cubrió al menos la mitad del tiempo en movimiento: igual que en
   el rodillo. Los huecos se llenan con la potencia promedio.
2. **Frecuencia cardiaca**, si cubrió al menos la mitad del tiempo en movimiento. Los huecos se
   llenan con el gasto promedio de la rodada. Si tu pulsera agrega su frecuencia cardiaca
   después, las calorías se calculan otra vez, salvo que la rodada tenga potencia.
3. Si no, **velocidad y subida**, con la velocidad promedio de cada 30 segundos:

| Velocidad | MET |
| --- | --- |
| Menos de 3 km/h | 1,0 |
| 3 a 16 km/h | 4,0 |
| 16,1 a 19,2 km/h | 6,8 |
| 19,3 a 22,4 km/h | 8,0 |
| 22,5 a 25,6 km/h | 10,0 |
| 25,7 a 30,5 km/h | 12,0 |
| 30,6 km/h o más | 16,8 |

```
kcal activas = suma de (MET - 1) x kg x horas + subida
subida       = (kg + 10) x 9,81 x metros subidos / 0,24 / 4184
```

Los MET son los valores del Compendio para ciclismo de ruta [1]. La subida es el trabajo físico
de elevarte a ti y a una bici de 10 kg con 24 % de eficiencia. Sumarla a los MET de velocidad es
decisión propia de la app.

La distancia viene de un sensor de rueda si lo hay; si no, del GPS de la pulsera si también registró la rodada;
y si no, del teléfono. Las reglas son las mismas que en las [carreras](#carreras-y-cinta).

**Ejemplo.** Una hora a 20 km/h con 300 m de subida y 80 kg: 560 + 264 = **824 kcal**. La velocidad
dice poco del esfuerzo con viento, en grupo o en bajada, así que una banda o un medidor de
potencia cambian mucho el resultado aquí.

## Carreras y cinta

1. **Frecuencia cardiaca**, si cubrió al menos la mitad del tiempo en movimiento. Los huecos se
   llenan con el gasto promedio de la carrera.
2. Si no, **velocidad y subida**, con las ecuaciones del Colegio Americano de Medicina
   del Deporte (ACSM) [11], sin la parte de reposo:

```
desde 8 km/h (134 m/min): oxígeno = 0,2 x metros por minuto
más lento (caminar):      oxígeno = 0,1 x metros por minuto
subida:                   oxígeno = 0,9 x metros subidos
kcal activas = oxígeno (ml por kg) x kg / 1000 x 5
```

Las caminatas grabadas en la pestaña Correr siguen las mismas reglas.

**De quién es la distancia.** Si la pulsera registró la carrera con su propio GPS, su ruta va antes que la del
teléfono: la app supone que una pulsera en la muñeca ve mejor el cielo que un teléfono en el bolsillo.
La del teléfono se queda cuando la de la pulsera

- omite más de 5 % más del tiempo que la del teléfono,
- salta en más de 2 % de sus puntos, o
- da una distancia que difiere más de 15 % de una ruta del teléfono sin huecos.

Los tramos cortos que le faltan a la pulsera se completan con la distancia del teléfono. La subida siempre viene
del teléfono. Estos límites son decisión propia de la app.

El oxígeno se convierte en energía a 5 kcal por litro. Dicho simple, correr cuesta
**1 kcal por kg por km** a cualquier velocidad, caminar la mitad, y cada 100 m de subida suman
0,45 kcal por kg.

**Ejemplo.** 10 km en una hora con 100 m de subida y 80 kg: 800 + 36 = **836 kcal**.

Las ecuaciones funcionan mejor por encima de 8 km/h y entre 3 y 6 km/h. Un trote lento entre
esos rangos cuenta como caminar, así que da de menos. El ACSM usa 1,8 para la subida al caminar; la app usa
0,9 en ambos casos, así que las caminatas empinadas también dan de menos. La inclinación de la cinta no se
conoce y no se cuenta. Si corriges la distancia de una carrera en cinta al terminar, las
calorías se ajustan. La subida sale de la altura del GPS, suavizada y contada en pasos de al menos 3 m.

## Actividades registradas a mano

Si escribes las calorías, se usan tal cual. Si no:

```
kcal activas = (MET x esfuerzo - 1) x kg x horas
esfuerzo: suave 0,75, moderado 1,0, intenso 1,25
```

Los tres factores de esfuerzo son decisión propia de la app.

Si tu pulsera midió tu frecuencia cardiaca durante al menos la mitad de la actividad, el
[cálculo por frecuencia cardiaca](#calorías-a-partir-de-la-frecuencia-cardiaca) reemplaza esta estimación. Las calorías
o la frecuencia cardiaca que escribiste se quedan.

| Actividad | MET | Comparado con el Compendio 2024 [1] |
| --- | --- | --- |
| Fútbol | 7,0 | Igual: informal, 7,0 (un partido competitivo es 9,5) |
| Fútbol sala | 7,8 | Igual |
| Básquetbol | 7,5 | Igual: en general. Un partido es 8,0 |
| Tenis | 6,8 | Igual: en general. Individuales 8,0, dobles 4,5 a 6,0 |
| Pádel | 6,0 | No aparece. Estimación propia de la app |
| Vóleibol | 4,0 | Igual. Competitivo 6,0 |
| Bádminton | 5,5 | Igual: juego social. Competitivo 7,0 |
| Natación | 6,0 | Igual: sin prisa. Largos 5,8 a 9,8 |
| Senderismo | 6,0 | Igual |
| Caminata | 3,8 | Igual: a 4,5 a 5,5 km/h |
| Ciclismo | 7,0 | Igual: general |
| Baile | 5,0 | Igual que el baile folclórico moderado. Otros tipos 3,8 a 9,8 |
| Yoga | 2,3 | Igual |
| Artes marciales | 7,5 | Entre 5,3 (principiantes) y 10,3 (ritmo moderado) |
| Escalada | 7,0 | Entre 5,8 (fácil a moderada) y 7,3 (difícil) |
| Otro | 5,0 | Valor medio propio de la app |

**Ejemplo.** Una hora de fútbol con 80 kg: suave **340 kcal**, moderado **480 kcal**, intenso
**620 kcal**.

## Deportes de plugins

Un deporte instalado trae su propia fórmula. Puede usar minutos, esfuerzo, peso, distancia, tus
respuestas y las [calorías por frecuencia cardiaca](#calorías-a-partir-de-la-frecuencia-cardiaca)
de la app. La app mantiene el resultado entre 0 y 24 kcal por kg por hora, es decir 25 MET, más que
cualquier deporte del Compendio. Cuando una sesión se sigue en vivo, los sensores deben cubrir al
menos la mitad del tiempo para usar la cifra de frecuencia cardiaca de toda la sesión.

Si tu pulsera cubrió al menos el 80 % de una sesión seguida con el teléfono, la fórmula del plugin se aplica
otra vez cuando ya sincronizó, con su frecuencia cardiaca donde ninguna banda midió. En una sesión
registrada a mano basta con la mitad.

El ejemplo de tenis usa la frecuencia cardiaca cuando la hay; si no, MET 8,0 en individuales, 4,5 en
dobles y 5,0 en práctica, sin las pausas. La fórmula de cada plugin está en su archivo; consulta
[API de plugins](plugin-api.md#plugins-de-deporte).

### Fútbol

El [ejemplo de fútbol](../../plugins/examples/soccer.fittrack) calcula la energía de cada segundo,
porque estar parado, caminar y hacer un sprint gastan cantidades muy distintas. Usa lo primero que tenga de esto:

1. **Frecuencia cardiaca**, con la [fórmula de la app](#calorías-a-partir-de-la-frecuencia-cardiaca). También cubre
   el esfuerzo que el movimiento no muestra, como los duelos, los saltos y los minutos de recuperación tras un sprint.
2. **Movimiento**, con la velocidad del GPS y lo rápido que cambia. Es el modelo de *potencia metabólica* de
   di Prampero y Osgnach [15], con el costo de correr de Minetti y Pavei [16]: acelerar en
   plano cuesta lo mismo que correr cuesta arriba.
3. **Tiempo**, cuando no se mide ninguna de las dos: `(MET x esfuerzo - 1) x kg x horas`, con MET 9,5 en un partido
   de competencia, 7,0 en un amistoso o entrenamiento, 7,8 en fútbol sala y 3,5 en fútbol caminando [1].

En los ajustes del plugin puedes poner primero el movimiento.

```
pendiente = (aceleración + 0,0037 x velocidad²) / 9,81
W por kg  = velocidad x costo(pendiente) x √(pendiente² + 1)
correr    = 4,66 x e^(-4 x pendiente) + 39,5 x pendiente      al acelerar o a ritmo constante
            4,66 x e^(13 x pendiente) - 8,34 x pendiente      al frenar
```

El movimiento lento usa las fórmulas del modelo para caminar. Las fórmulas se comprueban contra
**floodlight**, una biblioteca de código abierto para datos de partidos [17]. Ella usa 3,6 J por kg y
metro al correr a ritmo constante; el plugin usa 4,66, para correr sobre césped [18].

| Fase, con 80 kg | W por kg | kcal activas por minuto |
| --- | --- | --- |
| Caminar, 5 km/h | 3,2 | 3,6 |
| Trotar, 10 km/h | 13,1 | 15,0 |
| Correr, 17 km/h | 22,9 | 26,2 |
| Alta velocidad, 22 km/h | 30,3 | 34,8 |
| Sprint, 27 km/h | 38,4 | 44,1 |
| A 10 km/h, acelerando 2 m/s² | 29,0 | 33,2 |

- **El movimiento solo se queda corto.** En un estudio le faltó el 29 % de la energía medida en ejercicios
  con balón, y el 85 % en las pausas entre ellos [19]. Por eso va primero la frecuencia cardiaca.
- Estar parado cuenta al menos 0,3 kcal por kg por hora. En la arena, correr cuesta 1,6 veces y caminar 2,1
  veces más, las [cifras que se suelen dar](https://www.livescience.com/why-is-it-so-hard-to-walk-on-sand)
  (caminar, de 2,1 a 2,7). El primer número y la elección del más bajo son propios del plugin.
- **Bajo techo** no hay GPS, así que la velocidad sale de los pasos: 0,7 m cada uno hasta 140 por minuto, y por encima
  el largo de los ajustes (1 m al principio). Ambos largos son elección del plugin.
- **Con pulsera y sin el teléfono**, las cifras en vivo salen de la frecuencia cardiaca y de los pasos de la pulsera, con los
  mismos largos de paso. Cuando la pulsera se sincroniza, cada segundo se vuelve a calcular con estas fórmulas a partir de lo
  que ella registró. La velocidad sale entonces de los puntos de su ruta GPS, suavizados con el segundo anterior y el siguiente.

## Entrenamientos de una pulsera o un reloj

Los entrenamientos leídos de Health Connect, o de una pulsera Huawei conectada directamente, conservan
las **calorías activas que informó la pulsera o su app**. KinAttic no conoce esa fórmula y no cambia la cifra. Si no hay ninguna pero sí una
frecuencia cardiaca promedio, se usa el [cálculo por frecuencia cardiaca](#calorías-a-partir-de-la-frecuencia-cardiaca)
en toda la duración. Ejemplo: 45 minutos a un promedio de 140 lpm dan **550 kcal**. Sin ninguna de las
dos, el entrenamiento cuenta como tiempo pero no suma calorías.

Si la pulsera grabó un entrenamiento que también seguiste en KinAttic y coinciden al menos en la
mitad del más corto, en el tiempo que comparten solo cuenta el de KinAttic. Si el de la pulsera
siguió al menos 10 minutos fuera de tus entrenamientos de KinAttic, el resto se suma como una entrada
aparte: las calorías de la pulsera menos las ya contadas. Ejemplo: la pulsera registra una caminata de 63 minutos con **200 kcal** y tú
seguiste en ella una carrera de 10 minutos con 82 kcal. El día cuenta 82 + 118 = 200 kcal. Un
entrenamiento de la pulsera que asociaste a mano no suma nada propio. El resto nunca recibe menos de la mitad de
lo que le tocaría por su parte del tiempo, porque seguías en movimiento. Ese límite es decisión propia de la app.

Lo que la pulsera midió en el tiempo compartido no se pierde: su frecuencia cardiaca y su ruta entran en tu
entrenamiento de KinAttic, como se describe en [frecuencia cardiaca](#calorías-a-partir-de-la-frecuencia-cardiaca)
y en [carreras](#carreras-y-cinta).

## El día completo

```
gasto   = gasto en reposo x vida diaria + kcal activas de los entrenamientos + plugins de dispositivos
balance = comida - gasto
```

- **Vida diaria** es lo que eliges en el perfil corporal, para todo lo que pasa fuera de los
  entrenamientos: 1,2 (trabajo de escritorio), 1,375 (de pie parte del día) o 1,55 (trabajo activo).
  Son valores comunes elegidos por la app. Los niveles de actividad física de la FAO y la OMS son
  más altos (1,40 a 1,69 en una vida sedentaria [12]) porque incluyen el ejercicio, que la app suma aparte.
- **Los pasos no se convierten en calorías.** Son parte de la vida diaria.
- **Los plugins de dispositivos** pueden sumar o restar energía por una lectura. El termómetro de ejemplo
  suma 10 % del gasto en reposo por cada grado de fiebre, una cifra redonda del propio plugin. La app limita
  cada plugin a la mitad de tu gasto en reposo.
- **La proyección de peso** toma 7.700 kcal por kg de peso corporal. Esta regla común simplifica
  demasiado: la cifra real depende de la grasa corporal y de cuánto bajas [13].
  Además, la proyección hace que el ritmo baje con el tiempo, en 24 kcal al día por cada kg que cambió el
  cuerpo [20], porque un cuerpo más liviano quema menos. Cuánto pueden fallar un pesaje (0,5 kg) y un
  registro de comidas (250 kcal al día) es una estimación propia de la app.

Ejemplo: 1.755 x 1,2 = 2.106 kcal, más el entrenamiento de gym de 45 minutos (216) = 2.322 kcal.

**Entrenamientos guardados.** Un pesaje nuevo no cambia las calorías de los entrenamientos que ya
hiciste: cada uno usa el peso, la edad y la frecuencia cardiaca en reposo de su propio día. Los entrenamientos
anteriores a ese pesaje conservan la cifra que tienen.

**Cuando una pulsera agrega datos**, el entrenamiento se calcula otra vez. KinAttic revisa los entrenamientos de los
últimos 3 días después de cada sincronización, y una vez cada uno de los más antiguos. La cifra que tenía antes
también se conserva.

En diciembre de 2026 los valores de esfuerzo pasaron al Compendio 2024. La primera vez que abres esa versión, o
que restauras en ella una copia de seguridad anterior, la app vuelve a calcular todos los entrenamientos
guardados, una sola vez, con las fórmulas de esta página:

- **Entrenamientos de gym, rodadas en rodillo, rodadas al aire libre, carreras y actividades registradas a
  mano** reciben calorías nuevas cuando el resultado es distinto. Todo lo demás queda igual.
- **No cambian:** las calorías que escribiste, las que informó tu pulsera, las sesiones seguidas en vivo con
  un plugin de deporte y los entrenamientos a los que les faltan datos. Las calorías escritas no llevan marca,
  así que una actividad registrada a mano solo se actualiza cuando su cifra es exactamente la que la app había sugerido.
- **Las cifras anteriores se conservan** en los datos de la app y en las copias de seguridad.

## Límites conocidos

- **1 MET no es igual para todos.** Un estudio encontró que 1 kcal por kg por hora es cerca de 20 % más
  de lo que la gente gasta de verdad en reposo [14]. Además, los MET son promedios de adultos de 19 a 59 años [1].
- **Dos valores de reposo.** Las estimaciones por MET restan 1 kcal por kg por hora; la frecuencia
  cardiaca y la potencia restan tu gasto en reposo de Mifflin-St Jeor. La diferencia es pequeña: 80 contra 73
  kcal por hora para la persona del ejemplo.
- **Un pequeño traslape.** El factor de vida diaria también corre durante un entrenamiento. Para la persona
  del ejemplo son 15 kcal por hora de ejercicio.
- **Después del entrenamiento.** El gasto extra mientras te recuperas no se suma.

## Estudios y fuentes

1. Herrmann SD y otros. 2024 Adult Compendium of Physical Activities: a third update of the energy costs of human activities. *J Sport Health Sci* 2024;13(1):6-12. [Artículo](https://pmc.ncbi.nlm.nih.gov/articles/PMC10818145/), [valores](https://pacompendium.com/). Los códigos como 02054 son sus números de entrada.
2. 2011 Compendium of Physical Activities. [Valores](https://fitmum.ku.dk/2011_Compendium_of_Physical_Activities.pdf).
3. Mifflin MD y otros. A new predictive equation for resting energy expenditure in healthy individuals. *Am J Clin Nutr* 1990;51(2):241-7. [Resumen](https://scilit.com/publications/baea50d2626845fffaf0b891044acad3).
4. Keytel LR y otros. Prediction of energy expenditure from heart rate monitoring during submaximal exercise. *J Sports Sci* 2005;23(3):289-97. [Resumen](https://pubmed.ncbi.nlm.nih.gov/15966347/).
5. Tanaka H, Monahan KD, Seals DR. Age-predicted maximal heart rate revisited. *J Am Coll Cardiol* 2001;37:153-6. [Resumen](https://pubmed.ncbi.nlm.nih.gov/11153730/).
6. Haltom RW y otros. Circuit weight training and its effects on excess postexercise oxygen consumption. *Med Sci Sports Exerc* 1999;31(11):1613. [Resumen](https://journals.lww.com/acsm-msse/Fulltext/1999/11000/Circuit_weight_training_and_its_effects_on_excess.18.aspx).
7. Farinatti PT, Castinheiras Neto AG. The effect of between-set rest intervals on the oxygen uptake during and after resistance exercise sessions performed with large- and small-muscle mass. *J Strength Cond Res* 2011;25(11):3181-90. [Resumen](https://pubmed.ncbi.nlm.nih.gov/21993043/).
8. Reis VM y otros. Are wearable heart rate measurements accurate to estimate aerobic energy cost during low-intensity resistance exercise? *PLoS ONE* 2019;14(8):e0221284. [Artículo](https://pmc.ncbi.nlm.nih.gov/articles/PMC6705857/).
9. Matomäki P, Linnamo V, Kyröläinen H. A comparison of methodological approaches to measuring cycling mechanical efficiency. *Sports Med Open* 2019;5:23. [Artículo](https://pmc.ncbi.nlm.nih.gov/articles/PMC6557926).
10. Carlsson M y otros. Gross and delta efficiencies during uphill running and cycling among elite triathletes. *Eur J Appl Physiol* 2020;120(5):961-8. [Artículo](https://pmc.ncbi.nlm.nih.gov/articles/PMC7181553/).
11. American College of Sports Medicine metabolic equations for walking and running. [Tabla](https://www.depts.ttu.edu/ksm/_documents/grad/acsm_comps/6a_Formulas_for_Met_Calucations-Table_7.3.pdf).
12. FAO, OMS y UNU. Human energy requirements, 2001. [Capítulo 5](https://www.fao.org/4/y5686e/y5686e07.htm).
13. Hall KD. What is the required energy deficit per unit weight loss? *Int J Obes* 2008;32(3):573-6. [Artículo](https://pmc.ncbi.nlm.nih.gov/articles/PMC2376744).
14. Byrne NM y otros. Metabolic equivalent: one size does not fit all. *J Appl Physiol* 2005;99(3):1112-9. [Resumen](https://pubmed.ncbi.nlm.nih.gov/15831804/).
15. di Prampero PE, Osgnach C. Metabolic power in team sports, part 1: an update. *Int J Sports Med* 2018;39(8):581-7. [Resumen](https://www.thieme-connect.de/products/ejournals/abstract/10.1055/a-0592-7660).
16. Minetti AE, Pavei G. Update and extension of the 'equivalent slope' of speed changing level locomotion in humans. *J Exp Biol* 2018;221:jeb182303. [Artículo](https://journals.biologists.com/jeb/article/221/15/jeb182303/19414/Update-and-extension-of-the-equivalent-slope-of).
17. floodlight, biblioteca Python de código abierto (`MetabolicPowerModel`, 1.2.0, MIT). [PyPI](https://pypi.org/project/floodlight/).
18. Savoia C y otros. The validity of an updated metabolic power algorithm based upon di Prampero's theoretical model in elite soccer players. *Int J Environ Res Public Health* 2020;17(24):9554. [Artículo](https://mdpi.com/1660-4601/17/24/9554).
19. Buchheit M y otros. Monitoring locomotor load in soccer: is metabolic power, powerful? [Resumen](https://www.iat.uni-leipzig.de/datenbanken/iks/ta/Record/4037848).
20. Hall KD y otros. Quantification of the effect of energy imbalance on bodyweight. *Lancet* 2011;378(9793):826-37. [Artículo](https://pmc.ncbi.nlm.nih.gov/articles/PMC3880593/).
