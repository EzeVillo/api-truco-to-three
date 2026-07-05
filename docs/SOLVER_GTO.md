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

**Abstracción de manos (casi lossless)**: la clave del infoset no usa las 3 cartas exactas sino
la **clase de mano** = (rangos de truco ordenados + tanto de envido), ~1.476 clases en vez de
9.880 manos. En la historia observable de cada jugador, sus *propias* cartas jugadas se
registran por rango (dos manos de la misma clase evolucionan a la misma clave) y las del
*rival* por carta exacta (sus palos informan las creencias de envido). Lo único que se pierde
es la inferencia de qué palos exactos le bloqueás vos al envido rival — despreciable. El efecto
práctico es densidad de visitas ×5-7 en las decisiones profundas.

**Explotabilidad (cota inferior, estilo local best response)**: tras resolver cada marcador se
mide cuánto le gana un **agente codicioso** a la estrategia promedio: en cada decisión evalúa
sus acciones con rollouts contra el promedio y elige la mejor. Como eso es *una* estrategia
concreta, su ganancia subestima el best response exacto: `explotabilidad ≥ ε̂` con
`ε̂ = max(0, BRmano + BRpie − 1)`. Si ε̂ es chico, ni ese explotador saca ventaja (buena señal,
no certificado formal — el best response exacto es infactible: el árbol público con cartas
exactas tiene ~10⁹ secuencias). La vara complementaria es el **chequeo contra la forma cerrada
de 2-2** (V=0.7504) que el reporte imprime como delta.

**Memoria**: la tabla crece con las iteraciones. Dos válvulas la acotan: cada subjuego se
**exporta a disco y se descarta** apenas se resuelve (solo hay uno vivo a la vez), y
`solver.maxNodesPerState` (default 6M) frena la creación de infosets nuevos al llegar al tope —
desde ahí las iteraciones siguen refinando los casilleros ya descubiertos (los más visitados,
que son los relevantes) sin crecer.

## Arquitectura

| Pieza             | Rol                                                                                                                                                                                                                                                                    |
|-------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Cards`           | Cartas como enteros 0..39 con jerarquía de truco y tantos precalculados.                                                                                                                                                                                               |
| `RoundState`      | Motor puro de una round: espeja exactamente la máquina de estados de `Match`/`Round` (turnos, checkpoints, envido/truco, ancho de espada, QYMVAM, fold, punto exacto).                                                                                                 |
| `SubgameSolver`   | MCCFR external sampling sobre "una round que arranca con marcador (a,b)", con promediado lineal (LCFR).                                                                                                                                                                |
| `GameValueSolver` | Descomposición por marcador estilo *match equity table*: resuelve los 9 estados (0..2, 0..2) de atrás hacia adelante — (2,2) primero — porque toda round suma ≥1 punto (es un DAG). Entrega cada subjuego resuelto al listener para exportar y recién ahí lo descarta. |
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
| `libro-a-b.tsv.gz`      | La política completa por infoset (`clave → visitas → acción:prob`), consumible por el bot.                                                                      |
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

> **Lección de la corrida 2026-07-03**: los lotes en paralelo (`-Dsolver.only=a,b;c,d`)
> **reparten** `maxNodesPerState` entre los marcadores y matan de hambre a los de árbol grande.
> (1,2) con 12M nodos quedó en explotabilidad ≥0,71, mientras (2,1) con los mismos 12M cerró en
> 0,25. Por eso: **cada marcador solo, con todo el tope de nodos (~25M) y todo el heap**. Los
> lotes conviene reservarlos solo para celdas de árbol chico si hace falta apurar.

Respetá el orden (nivel 4 → 0): cada marcador hereda como terminales los valores
checkpointeados de sus sucesores, así que estos tienen que estar **bien convergidos** antes.
Mirá `explotabilidad≥ε̂` en `corrida.log` después de cada uno (apuntá a < 0,30); si un sucesor
quedó feo, rehacelo antes de bajar de nivel. El `;` va entre comillas solo en los lotes — estos
comandos no lo tienen, así que se copian tal cual (Git Bash o PowerShell).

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

Heap: `10g` es el valor probado con 25M nodos en 16 GB (así corrió el 2-2). Si tu máquina
aguanta, subilo a 12-14g (más aire de GC); si alguna tira `OutOfMemoryError`, bajá
`maxNodesPerState` a 20M. El tiempo escala lineal con las iteraciones — calibrá contra lo que
veas en `corrida.log`.

Qué mejora con más iteraciones y qué no:

- **Mejora mucho**: la tabla de valores V(a,b), las estrategias de los marcadores altos y
  todas las decisiones de primer nivel (aperturas, respuestas al primer canto).
- **Mejora con rendimiento decreciente**: las decisiones profundas; en marcadores que tocan el
  tope de nodos, ε̂ se aplana (las líneas nunca materializadas quedan uniformes) — subir el
  tope requiere RAM, no tiempo.
- **Cómo saber si alcanzó**: la cota `explotabilidad≥ε̂` por marcador (idealmente < 0,05) y el
  delta de V(2,2) contra el exacto 0,7504.

## Resultados de referencia (30k base, con abstracción, 2026-07-03)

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

- **Ir ganando envenena**: V(1,0) y V(2,0) < 0.5. Quien está en 2 no puede aceptar ningún canto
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
- **La abstracción de manos es casi lossless, no lossless**: pierde la inferencia de qué palos
  exactos bloquea la mano propia al envido rival. Si algún día hiciera falta lossless, habría
  que volver a claves exactas y pagar la densidad.
- Las decisiones profundas de los marcadores tempranos siguen siendo la zona menos convergida;
  para una línea concreta (p. ej. la "encerrona" del pie en (2,1)) puede convenir el análisis
  exacto de ese spot, como se hizo con 2-2.
- La memoria pico es ~un subjuego más los dos retenidos para reportes (el resto se descarta),
  acotada por `solver.maxNodesPerState`; el heap del task `test` se ajusta con `-PsolverHeap`
  (default `4g`).
