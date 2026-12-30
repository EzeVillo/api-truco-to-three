# El solver decide por los bots

> Decisión de dominio no obvia. Verificá contra el estado actual del código antes de asumir que
> sigue vigente.

Los bots, casuales y de campaña, mezclan dos jugadores: el **solver** (la estrategia de equilibrio
calculada en [`SOLVER_GTO.md`](../SOLVER_GTO.md)) y el **bot de siempre** (`BotDecisionEngine` con su
personalidad). `BotProfile.solverShare` dice qué porcentaje de las decisiones toma el solver.
Hacia afuera se muestra como un rasgo más de la personalidad: «pragmático».

## Cómo se decide un turno

`ExecuteBotTurnCommandHandler` sortea en cada decisión quién juega. Si le toca al solver:

1. Si hay una acción que **gana el set en el acto** sin depender de cartas ocultas
   (`RoundState.winsForSure`), la hace. Querer un envido nunca cuenta como seguro.
2. Si no, busca la situación en el libro y sortea entre las acciones con sus probabilidades.
3. Si la situación no está, si el archivo falta o si no se puede reconstruir la ronda, decide el bot
   de siempre. **Que falte el libro nunca impide arrancar ni jugar.**

Sortear por decisión, y no por partida, hace que un bot intermedio se equivoque de a ratos en vez de
ser dos rivales distintos.

**Un aviso por vez.** Al arrancar una ronda, el bot mano recibe dos avisos del mismo turno
(`RoundStarted` y `TurnChanged`). Como las jugadas se sortean, atenderlos en paralelo hacía que la
segunda decisión saliera del estado viejo: casi siempre se rechazaba, pero podía jugarse de más.
`AsyncBotActionExecutor` atiende un aviso por bot y partida; el que llega mientras tanto se procesa
después, con el estado nuevo.

## Qué ve el solver

La situación depende de todo lo que pasó en la ronda, no sólo de lo que está a la vista. Por eso
`Round` registra cada acción pública (`RoundAction`) y se guarda en el JSON `current_round`.
`Match.getRoundHistoryFor` arma lo que ve una silla: sus tres cartas, las acciones y el tanto que
cantó el rival si hubo envido querido. **Las cartas ocultas del rival no salen del agregado**:
`SolverSituation` las rellena con unas cualesquiera, que no influyen en la clave ni en las acciones.

El marcador inicial de la ronda tampoco se guarda: se deduce de la historia y los puntos actuales.

Las rondas guardadas antes de este cambio no traen historia. La reconstrucción no coincide con las
acciones disponibles y juega el bot de siempre; desde la ronda siguiente entra el solver.

## Dificultad

- **Campaña**: `100 × √((100 − puesto) / 99)`. El puesto 100 es el bot de siempre y el 1 es el solver
  puro. La raíz compensa que las primeras decisiones del solver cambian poco el resultado y las
  últimas mucho: así la dificultad sube pareja puesto a puesto.
- **Casuales**: El Nash de Espadas (por el equilibrio de Nash y el as de espadas) 100 %, El Temerario 50 % y los demás 70 %. Con más que eso las
  personalidades dejan de notarse.

Partidas al mejor de 5 que cada bot le gana al solver puro (simuladas el 2026-12-28, ±1,1 puntos):

| Puestos | Solver | Antes | Ahora | | Puestos | Solver | Antes | Ahora |
|---|---:|---:|---:|---|---|---:|---:|---:|
| 91-100 | 0-30 % | 12,5 % | 16,2 % | | 41-50 | 71-77 % | 12,5 % | 34,4 % |
| 81-90 | 32-44 % | 11,8 % | 20,8 % | | 31-40 | 78-83 % | 14,1 % | 35,9 % |
| 71-80 | 45-54 % | 13,1 % | 23,1 % | | 21-30 | 84-89 % | 12,3 % | 38,3 % |
| 61-70 | 55-63 % | 13,0 % | 27,6 % | | 11-20 | 90-95 % | 14,1 % | 43,1 % |
| 51-60 | 64-70 % | 12,0 % | 30,2 % | | 1-10 | 95-100 % | 13,0 % | 46,7 % |

Antes la dificultad era la misma en toda la escalera. En esas partidas, el 2,9 % de las decisiones del
solver cayó fuera del libro: son situaciones a las que se llega por jugadas que el solver no haría.

## El archivo

`solver.bin` (184 MB, 26,1 millones de situaciones) no se carga en el heap, porque el servidor
tiene 512 MB: `SolverBookFile` lo mapea y cada consulta toca un par de páginas, que quedan en la caché
del sistema operativo. La ruta es `TRUCO_SOLVER_BOOK` (por defecto, `solver.bin` en el directorio de trabajo). El formato está en
el Javadoc de `SolverBookFile`.

No entra en git (GitHub rechaza archivos de más de 100 MB). Se genera con `SolverBookWriter` y se
publica como asset del release `solver-libro-1`; `release.yml` lo baja, verifica su SHA-256 y el
`Dockerfile` lo copia a la imagen. Para cambiar el libro: subir el asset con otro número y actualizar
el tag y el hash en el workflow.

Si cambian las reglas, las acciones o `RoundState.infosetKey()`, el libro deja de servir y hay que
resolver todo de nuevo. `RoundVsSolverEquivalenceTest` y `BotSolverDecisionTest` avisan si el motor del
solver se separa del dominio.
