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

**Memoria**: los infosets usan cartas e historia exactas (sin abstracción), así que la tabla
crece con las iteraciones. Dos válvulas la acotan: los subjuegos que los reportes no consultan
se descartan al terminar, y `solver.maxNodesPerState` (default 6M) frena la creación de
infosets nuevos al llegar al tope — desde ahí las iteraciones siguen refinando los casilleros
ya descubiertos (los más visitados, que son los relevantes) sin crecer en memoria.

## Arquitectura

| Pieza | Rol |
|---|---|
| `Cards` | Cartas como enteros 0..39 con jerarquía de truco y tantos precalculados. |
| `RoundState` | Motor puro de una round: espeja exactamente la máquina de estados de `Match`/`Round` (turnos, checkpoints, envido/truco, ancho de espada, QYMVAM, fold, punto exacto). |
| `SubgameSolver` | MCCFR external sampling sobre "una round que arranca con marcador (a,b)", con promediado lineal (LCFR). |
| `GameValueSolver` | Descomposición por marcador estilo *match equity table*: resuelve los 9 estados (0..2, 0..2) de atrás hacia adelante — (2,2) primero — porque toda round suma ≥1 punto (es un DAG). |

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

- `solver.iterations`: iteraciones MCCFR *base* por marcador (los marcadores decisivos reciben
  un multiplicador ×2/×4/×8). Más iteraciones ⇒ mejor convergencia (el costo es ~lineal).
- `solver.playouts`: playouts Monte Carlo para estimar el valor de cada marcador.
- `solver.maxNodesPerState`: tope de infosets por marcador (default 6.000.000; acota memoria).
- `solver.seed`: semilla (default fija, para reproducibilidad).
- `-PsolverHeap`: heap del JVM de tests (default `4g`).
- Reporte incremental en `build/reports/solver/solver-gto.txt` (y stdout) — se puede mirar
  mientras corre.

### Corrida larga (dejarla toda la noche)

El tiempo escala lineal con las iteraciones (referencia: base 30k ≈ 1,5 min de solve en una
máquina de escritorio). La memoria NO debe escalar con ellas: hay que fijar el tope de nodos
según el heap disponible. Regla: `heap ≈ maxNodesPerState × 0,3 KB × 3` (el subjuego en curso
más los dos retenidos para reportes), dejando margen para el sistema operativo.

Receta para una máquina de **16 GB de RAM** (≈ 4-6 horas de cómputo):

```bash
./gradlew test --tests "com.villo.truco.solver.GtoSolverExplorationTest" \
  -Dsolver.run=true \
  -Dsolver.iterations=5000000 \
  -Dsolver.playouts=2000000 \
  -Dsolver.maxNodesPerState=10000000 \
  -PsolverHeap=10g
```

Qué mejora con una corrida larga y qué no:

- **Mejora mucho**: la tabla de valores V(a,b) (el error del playout con 2M de muestras baja a
  ±0,001), las estrategias de los marcadores altos (2-2, 2-1, 1-2) y todas las decisiones de
  *primer nivel* (aperturas, respuestas al primer canto).
- **Mejora con rendimiento decreciente**: las decisiones profundas de los marcadores tempranos
  (p. ej. tercera mano de la round en 0-0). El cuello es el conteo de infosets exactos, no las
  iteraciones; la solución de fondo es la abstracción por clases de mano (ver próximos pasos).
- Si la corrida se corta (Ctrl+C, reinicio), no se pierde nada ya impreso en el reporte, pero
  el solve no es reanudable: cada corrida arranca de cero.

## Resultados de referencia (30k base, 2026-07-02)

Tabla de valores `V(a,b)` = P(gana el game) de quien es **mano de la round** con marcador
(mano=a, pie=b):

```
V(0,0)=0.50   V(0,1)=0.58   V(0,2)=0.55
V(1,0)=0.42   V(1,1)=0.50   V(1,2)=0.59
V(2,0)=0.42   V(2,1)=0.55   V(2,2)=0.73
```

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
  ambos es indiferencia, no preferencia. El MCCFR estimó V(2,2)≈0.727 — consistente con el
  valor exacto, con sesgo por convergencia incompleta.

## Limitaciones y próximos pasos

- **Sin abstracción de manos**: los infosets usan las 3 cartas exactas + historia pública exacta.
  Los marcadores tempranos tienen millones de infosets y las decisiones profundas (p. ej. el pie
  en (2,1) tras la primera carta del mano) quedan con poca densidad de visitas. Próximo paso
  natural: clase de mano = (multiset de rangos de truco, tanto) — ~1.476 clases, densidad ×7.
- **Sin medición de explotabilidad**: falta un cálculo de best response para certificar la
  distancia al equilibrio. Hasta entonces, los valores son estimaciones convergentes pero sin
  cota formal.
- La memoria pico es ~un subjuego más los dos retenidos para reportes (el resto se descarta),
  acotada por `solver.maxNodesPerState`; el heap del task `test` se ajusta con `-PsolverHeap`
  (default `4g`).
