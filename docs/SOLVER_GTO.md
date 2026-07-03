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
- Reporte en `build/reports/solver/solver-gto.txt` (y stdout).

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
- La memoria pico es ~un subjuego (los solvers no consultados por reportes se descartan);
  el task `test` corre con `maxHeapSize=4g`.
