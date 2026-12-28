# Solver GTO (equilibrio aproximado) del game a 3 puntos

Herramienta de análisis en `src/test/java/com/villo/truco/solver/` que aproxima el **equilibrio
de Nash** del game a 3 puntos (2 jugadores, suma cero) mediante **MCCFR con muestreo externo**
(counterfactual regret minimization). Es *tooling de investigación en scope de test*: no forma
parte del código de producción ni afecta la cobertura JaCoCo ni las reglas de ArchUnit
(`DoNotIncludeTests`).

## Para qué sirve

- Obtener el **"% real"** de cada situación: probabilidad de ganar el game bajo juego óptimo de
  ambos lados, independiente de cualquier política/personalidad de bot.
- Validar (o refutar) heurísticas del bot (`EnvidoDecisionPolicy`, futuras tablas de apertura)
  contra la estrategia de equilibrio.

## Cómo funciona por dentro

**No es fuerza bruta.** Simular millones de partidas al azar mide el valor de *una política
dada*, no del juego; y recorrer el árbol completo estilo ajedrez (minimax) no aplica porque hay
información oculta: en equilibrio la jugada óptima es una **mezcla de probabilidades** (como el
bluff en póker), no una "mejor jugada" determinista.

Lo que se usa es **CFR con Monte Carlo** (counterfactual regret minimization, la técnica de los
solvers de póker), en tres capas:

1. **Motor de reglas puro** (`RoundState`): el juego exacto del backend como función
   `(estado, acción) → estado`, sin Spring ni eventos. Su fidelidad no se asume: se verifica
   por fuzzing contra el agregado real (ver tests más abajo).

2. **MCCFR — aprendizaje por arrepentimiento.** La unidad es el *infoset*: lo que un jugador
   sabe en un punto de decisión = sus 3 cartas + todo lo público (cantos, respuestas, cartas
   jugadas, tantos revelados tras un quiero). Para cada infoset se guarda un **regret** por
   acción. El ciclo, millones de veces:

    1. Se reparten 6 cartas al azar.
    2. Se recorre la round: un jugador (alterna por iteración) prueba **todas** sus acciones en
       cada decisión suya; el rival juega muestreando su estrategia actual (*external sampling*).
    3. En cada decisión del primero:
       `regret[acción] += (pago que hubiera dado esa acción) − (pago de la mezcla actual)`.
    4. La estrategia de la iteración siguiente es proporcional a los regrets positivos
       (*regret matching*): de lo que más te arrepentís, más jugás.

   El teorema de base (Zinkevich et al., 2007) garantiza que la **estrategia promedio** de este
   proceso converge al equilibrio de Nash: ambos lados se auto-corrigen hasta que ninguno tiene
   de qué arrepentirse. El promedio usa ponderación lineal (LCFR) para que la fase inicial
   uniforme se diluya rápido.

3. **Descomposición por marcador.** Como toda round suma ≥1 punto, el marcador solo avanza:
   los 9 estados (0..2, 0..2) forman un DAG y se resuelven de atrás hacia adelante — (2,2)
   primero, (0,0) último — usando como pago terminal de cada round el valor ya resuelto del
   marcador al que se cae (con la mano alternada). Nunca se resuelve el game entero de una:
   solo rounds. Los marcadores decisivos (suma alta) reciben multiplicadores de iteraciones
   (×2/×4/×8) porque sus árboles son chicos y sus valores alimentan a todos los demás.

**Qué situaciones comparten casillero**: la clave del infoset no usa las cartas exactas.

- **Mano propia**: clase = rangos de truco ordenados + tanto de envido (~1.476 clases en vez de
  9.880 manos).
- **Cartas que mostró el rival**: rango + si repite el palo de una carta anterior. El palo en sí no
  informa nada que el rango no diga, salvo por las cartas que bloqueás vos.
- **Cuando el envido ya no se puede cantar y nadie declaró tantos**, el resto se decide solo por
  rangos: se descartan el tanto propio y los palos.

Lo que se pierde es la inferencia por cartas bloqueadas. No hace falta suponer que es despreciable:
el medidor de explotabilidad juega con las cartas exactas, así que lo que cueste aparece ahí.

**Explotabilidad (local best response, Lisý y Bowling 2017)**: tras resolver cada marcador se mide
cuánto le gana un explotador a la estrategia promedio. Usa solo lo que vería en la mesa: mantiene una
creencia sobre las 7.770 manos posibles del rival, la actualiza con cada acción observada y elige la
jugada con mejor valor esperado. `ε̂ = BRmano + BRpie − 1`. Es *una* estrategia concreta, así que
`explotabilidad ≥ ε̂`: un ε̂ chico es buena señal, no un certificado. Por muestreo puede dar levemente
negativo.

> **Corrección del 2026-12-27.** Hasta esa fecha el explotador probaba sus jugadas sobre el reparto
> real, o sea que **veía las cartas ocultas**. Ese número no mide convergencia: en 2-2 da ~0,25
> incluso con la solución exacta. Las explotabilidades de las corridas de 2026-07 no son comparables
> con las actuales. El cálculo viejo quedó como `clairvoyantAdvantage`, solo para contrastar.

**Memoria**: `InfosetTable` guarda cada infoset en unos 60 bytes (clave de 64 bits + `float`), contra
unos 250 del `HashMap` anterior. Cada subjuego se **exporta y se descarta** al resolverse, y
`solver.maxNodesPerState` (default 6M) frena la creación de infosets: desde ahí los nuevos se juegan
uniforme y los existentes se siguen refinando.

## Arquitectura

| Pieza             | Rol                                                                                                                                                                                                                                                                    |
|-------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Cards`           | Cartas como enteros 0..39 con jerarquía de truco y tantos precalculados.                                                                                                                                                                                               |
| `RoundState`      | Motor puro de una round: espeja exactamente la máquina de estados de `Match`/`Round` (turnos, checkpoints, envido/truco, ancho de espada, QYMVAM, fold, punto exacto).                                                                                                 |
| `SubgameSolver`   | MCCFR external sampling sobre "una round que arranca con marcador (a,b)", con promediado lineal (LCFR).                                                                                                                                                                |
| `GameValueSolver` | Descomposición por marcador estilo *match equity table*: resuelve los 9 estados (0..2, 0..2) de atrás hacia adelante — (2,2) primero — porque toda round suma ≥1 punto (es un DAG). Entrega cada subjuego resuelto al listener para exportar y recién ahí lo descarta. |
| `InfosetTable` | Tabla compacta de regrets y estrategia acumulada. |
| `StrategyReports` | Tablas legibles por marcador: apertura del mano y respuestas del pie, por tanto.                                                                                                                                                                                       |

**Equivalencia garantizada por tests** (corren en CI):

- `CardsTest`: jerarquía y envido idénticos a `CardEvaluationService` (40 cartas y 9.880 manos).
- `RoundVsSolverEquivalenceTest`: fuzzing de miles de rounds aplicando cada acción en paralelo
  sobre el `Round` real del dominio y sobre `RoundState`, exigiendo igualdad de turno, acciones
  disponibles, puntos y terminación del game.
- `RoundStateRulesTest`: escenarios deterministas de las reglas finas de la variante.

## Cómo correr

```bash
./gradlew test --tests "com.villo.truco.solver.GtoSolverExplorationTest" \
  -Dsolver.run=true -Dsolver.iterations=30000 -Dsolver.playouts=200000
```

- `solver.iterations`: iteraciones MCCFR *base* por marcador (en corrida completa, los
  marcadores decisivos reciben un multiplicador ×2/×4/×8; en modo `only` se usa tal cual).
- `solver.playouts`: playouts Monte Carlo para estimar el valor de cada marcador.
- `solver.maxNodesPerState`: tope de infosets por marcador (default 6.000.000; acota memoria).
- `solver.brDeals` / `solver.brRollouts`: muestras para la cota de explotabilidad
  (defaults 2.000 / 32; `-Dsolver.brDeals=0` la desactiva).
- `solver.only=a,b`: resuelve **un solo marcador** (ver "modo por marcador").
- `solver.exportMinVisits`: umbral de visitas para entrar al libro exportado (default 20).
- `solver.resume=false`: ignora el checkpoint.
- `solver.seed`: semilla (default fija, para reproducibilidad).
- `-PsolverHeap`: heap del JVM de tests (default `4g`).

### Salidas — todo queda en `solver-output/` (durable, gitignoreada)

| Archivo                 | Contenido                                                                                                                                                       |
|-------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `marcador-a-b.txt`      | Tablas de estrategia por tanto de ese marcador: apertura del mano y respuestas del pie (a carta y a cada canto). Se escribe **apenas el marcador se resuelve**. |
| `libro-a-b.tsv.gz`      | La política completa por infoset: `infosetKey()` en hexadecimal, visitas y probabilidades en el orden de `legalActions()`.                                                                      |
| `checkpoint.properties` | Valor e iteraciones por marcador (reanudación).                                                                                                                 |
| `resumen.txt`           | Tabla de valores V(a,b) con lo mejor conocido hasta ahora (reescrito en cada corrida).                                                                          |
| `corrida.log`           | Historial de todas las corridas (solo se anexa).                                                                                                                |

Nada de esto vive en `build/`: sobrevive a `gradlew clean` y a cortar corridas. Lo caro que
NO se persiste son las tablas de regrets en crudo (gigabytes): por eso cortar a mitad de un
marcador pierde el progreso de **ese** marcador, y solo de ese.

### Reanudación y modo por marcador

El checkpoint es **por marcador** (`V.a-b` + `I.a-b` = con cuántas iteraciones se resolvió).

- **Corrida completa interrumpida**: relanzar el mismo comando saltea los marcadores ya
  resueltos con esas mismas iteraciones y rehace solo el que estaba en curso.
- **Modo por marcador** (`-Dsolver.only=a,b`, o un lote `-Dsolver.only=a,b;c,d`): resuelve
  únicamente esos marcadores usando como terminales los valores checkpointeados de sus
  sucesores (falla con mensaje claro si faltan). El MCCFR es **mono-hilo**, así que un lote de
  2-3 marcadores del **mismo nivel** corre en paralelo (un hilo cada uno) casi al precio de
  uno en una máquina multinúcleo. Los niveles — dentro de uno no hay dependencias, entre
  niveles sí:

  ```
  nivel 4: (2,2)   →   nivel 3: (2,1) (1,2)   →   nivel 2: (2,0) (1,1) (0,2)
      →   nivel 1: (1,0) (0,1)   →   nivel 0: (0,0)
  ```

  Ojo: (a,b) no es simétrico — (2,1) es "mano en 2, pie en 1" y (1,2) es lo contrario; son
  subjuegos distintos y hacen falta los dos. Memoria: `maxNodesPerState` es POR marcador, así
  que en un lote se multiplica — repartí: en 16 GB / heap 10g, ~25M solo, ~12M de a dos,
  ~8M de a tres.

**Runbook — corrida completa, un marcador por vez, en orden de dependencia.**

Respetá el orden (nivel 4 → 0): cada marcador hereda como terminales los valores checkpointeados de
sus sucesores, así que estos tienen que estar bien convergidos antes. Mirá `explotabilidad≥ε̂` en
`corrida.log` después de cada uno. El tope de nodos es **por marcador**: en un lote en paralelo se
reparte la memoria. Los comandos de abajo son los de julio; con la tabla compacta, 1-2 llegó a
ε̂ ≈ 0,035 con 5M de iteraciones, 32M de nodos y 2,3 GB de heap (ver resultados).

```bash
# Nivel 4 — la base de todo
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=2,2 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g

# Nivel 3
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=2,1 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=1,2 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g

# Nivel 2
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=2,0 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=1,1 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=0,2 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g

# Nivel 1
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=1,0 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=0,1 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g

# Nivel 0 — el game entero, el árbol más pesado
./gradlew test --tests "*.GtoSolverExplorationTest" -Dsolver.run=true -Dsolver.only=0,0 -Dsolver.iterations=100000000 -Dsolver.playouts=2000000 -Dsolver.maxNodesPerState=25000000 -PsolverHeap=10g
```

Heap: calculá unos 60 bytes por nodo más margen (32M de nodos ocuparon 2 GB).

Qué mejora con más iteraciones y qué no:

- **Mejora mucho**: la tabla de valores V(a,b), las estrategias de los marcadores altos y
  todas las decisiones de primer nivel (aperturas, respuestas al primer canto).
- **Mejora con rendimiento decreciente**: las decisiones profundas; en marcadores que tocan el
  tope de nodos, ε̂ se aplana (las líneas nunca materializadas quedan uniformes) — subir el
  tope requiere RAM, no tiempo.
- **Cómo saber si alcanzó**: la cota `explotabilidad≥ε̂` por marcador (idealmente < 0,05) y el
  delta de V(2,2) contra el exacto 0,7504.

## Marcador 1-2: antes y después (2026-12-27)

Mismo marcador, semilla y valor terminal V(2,2)=0,7504. "Espía" es el cálculo viejo, que ve las
cartas; ε̂ es el actual. Error de muestreo de ε̂: ~0,02 con 1.000 repartos y ~0,01 con 3.000.

| Versión | Iteraciones | Infosets | Memoria | Entrenamiento | ε̂ | Espía |
|---------|------------:|---------:|--------:|--------------:|---:|------:|
| Anterior, tope 4M | 600.000 | 4,0M | 965 MB | 103 s | 0,715 | 0,805 |
| Actual | 600.000 | 12,4M | 684 MB | 51 s | 0,214 | 0,417 |
| Actual | 1.500.000 | 20,1M | 1,3 GB | 97 s | 0,102 | — |
| Actual, tope 32M | 5.000.000 | 32,0M | 2,0 GB | 321 s | 0,035 | — |

La corrida de julio (100M de iteraciones, 25M de infosets, 12 h) daba 0,663 con el cálculo viejo.
El valor pasó de V(1,2)=0,547 a ≈0,51. En la última fila la tabla llegó al tope.

## Resultados: los 9 marcadores (2026-12-27)

`V(a,b)` = P(gana el game) del mano con marcador (mano=a, pie=b); ε̂ con error ~0,01. Corridas de 6M
de iteraciones y 40M de infosets (3M en 2-2), salvo 2-0, 0-1 y 0-0: 12M y 75M, con
`-XX:+UseParallelGC -Xmn300m -Xmx5300m`.

| Marcador | V | ε̂ | | Marcador | V | ε̂ | | Marcador | V | ε̂ |
|---|---:|---:|---|---|---:|---:|---|---|---:|---:|
| 0-0 | 0,530 | 0,017 | | 0-1 | 0,502 | 0,008 | | 0-2 | 0,331 | 0,042 |
| 1-0 | 0,501 | 0,016 | | 1-1 | 0,381 | 0,012 | | 1-2 | 0,516 | 0,042 |
| 2-0 | 0,304 | **0,111** | | 2-1 | 0,497 | 0,018 | | 2-2 | 0,750 | 0,000 |

**2-0 es el único sin converger**: 0,171 con 40M de infosets y 0,111 con 75M. Con la tabla llena, más
iteraciones casi no ayudan: lo limita la memoria. 0-1 y 0-0 usan su valor, así que heredan esa duda
aunque su ε̂ sea chico (ε̂ supone correctos los marcadores siguientes).

- **Ir 2-0 arriba, siendo mano, es malo, pero sin número confiable.** El ~30 % sale del marcador que
  no convergió: contra la estrategia «envido y después truco» el mano llegó a ~46 %.
- **Ir 2-0 arriba, siendo pie, no es malo.** Tiene un piso del 49,7 % que no depende del rival:
  rechazar todo envido; a un truco, QYMVAM con el rival en 0 o no querer con el rival en 1 (las dos
  llevan a 2-2 siendo mano, 75 %); y si el rival juega callado, irse al mazo (2-1 siendo mano,
  49,7 %). Jugando la mano en vez de irse, ~58 % contra el mejor rival hallado; el solver da ~67 %.
- **En 1-1 conviene ser pie** (~62 %); en 2-2, mano (75 %).
- **Irse al mazo a veces es correcto.** En 0-0, si el mano abre jugando callado, el pie se va ~43 %
  de las veces cuando puede matar la carta y ~59 % cuando no: regala 1 punto pero pasa a ser mano
  0-1, que vale 0,502, contra 0,470 que vale ser pie en 0-0. Hereda la duda del 2-0.

## Resultados de referencia (30k base, 2026-07-03, versión anterior)

Tabla de valores `V(a,b)` = P(gana el game) de quien es **mano de la round** con marcador
(mano=a, pie=b). **Preliminares**: a 30k iteraciones base la cota de explotabilidad por
marcador todavía es alta (ε̂ ≈ 0,3–0,8), o sea que estos valores siguen moviéndose — la
corrida larga es la que fija los números.

```
V(0,0)=0.53   V(0,1)=0.56   V(0,2)=0.51
V(1,0)=0.49   V(1,1)=0.48   V(1,2)=0.60
V(2,0)=0.48   V(2,1)=0.57   V(2,2)=0.74   (exacto 2-2: 0.7504)
```

En 2-2 la estrategia ya es casi pura: falta ≥99% con tanto ≥25, trampa (envido/real) ~100%
con tanto ≤6, mezcla en la zona de indiferencia (tanto 7 y 20-23). En (2,1), el pie que no
puede matar la primera carta del mano canta truco ~45% — consistente con la heurística de la
"encerrona".

Hallazgos estructurales (aproximados; mejorar con más iteraciones):

- **Ir ganando envenena** (*matizado arriba: vale para el mano, no para el pie*): V(1,0) y V(2,0) < 0.5. Quien está en 2 no puede aceptar ningún canto
  que gane (se pasaría de 3), así que el rival lo "quema" cantando barato cada round (+1 por
  no-quiero) y el marcador converge forzado hacia 2-2. La ventaja material se convierte en
  desventaja estratégica.
- **2-2 tiene solución exacta en forma cerrada** (verificada por enumeración completa de
  9.880 × 7.770 manos): el mano siempre canta; el pie está **forzado a querer** (no querer
  regala el punto que le falta al cantor, y subir es suicida: el cantor rechaza y la cadena
  previa hace pasar de 3 al que subió). Queriendo, **falta** la gana el mano si su tanto ≥ el
  del pie (empate es del mano) y **envido/real** la gana el mano si su tanto es *menor*
  (el ganador del tanto llega a 4 y pierde). Son eventos complementarios: el mano elige el
  lado bueno según su tanto y **V(2,2) exacta = E[max(p, 1−p)] = 0.7504**. Por tanto:
  33 → gana 100%; 0 → 99,4% (trampa); 22 → 50,7% (moneda). El cruce falta/trampa está en
  tanto ≈ 22-23, consistente con `EnvidoProbabilityCalculator`. En 2-2 envido y real envido
  son **equivalentes** (cualquier monto aceptado ≥ 2 pasa de 3): la mezcla del solver entre
  ambos es indiferencia, no preferencia. El MCCFR estima V(2,2)≈0.74 — consistente con el
  valor exacto, con sesgo por convergencia incompleta (el reporte imprime el delta).

## Limitaciones y próximos pasos

- **La explotabilidad es cota inferior, no certificado**: el best response exacto es infactible
  con cartas públicas exactas (~10⁹ secuencias públicas). ε̂ chico es evidencia fuerte pero no
  prueba formal; el chequeo exacto solo existe para 2-2 (forma cerrada).
- **La abstracción no es lossless**: pierde la inferencia de qué cartas exactas bloquea la mano
  propia al rival. Si algún día hiciera falta lossless, habría
  que volver a claves exactas y pagar la densidad.
- Las decisiones profundas de los marcadores tempranos siguen siendo la zona menos convergida;
  para una línea concreta (p. ej. la "encerrona" del pie en (2,1)) puede convenir el análisis
  exacto de ese spot, como se hizo con 2-2.
- La memoria pico es ~un subjuego más los dos retenidos para reportes (el resto se descarta),
  acotada por `solver.maxNodesPerState`; el heap del task `test` se ajusta con `-PsolverHeap`
  (default `4g`).
