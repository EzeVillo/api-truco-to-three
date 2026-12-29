# Logros de envido con "WIN_MATCH": van en SCORE_CHANGED, no en ENVIDO_RESOLVED

> Decisión de dominio no obvia. Verificá contra el estado actual del código antes de asumir que
> sigue vigente.

Los logros que dicen "WIN_MATCH" pero se ganan vía envido deben evaluarse en la rama `SCORE_CHANGED`
de `AchievementPolicy`, **no** en `ENVIDO_RESOLVED`.

**Por qué:** el orden real de emisión en Match es `EnvidoResolvedEvent → ScoreChangedEvent →
MatchFinishedEvent`. El `ProfileAchievementTrackingService` procesa cada evento de forma
independiente, por lo que en `ENVIDO_RESOLVED` el score todavía es el **previo** al envido y el
tracker nunca tenía el score final. Funcionaba por casualidad, pero era un acoplamiento implícito al
scoring.

**Cómo aplicar:** usar `previousScore` para validar el estado pre-envido y
`tracker.isScoreChangedByEnvido()` para confirmar que el `SCORE_CHANGED` provino del envido. El
contexto del envido (`lastEnvidoWinnerSeat`, `lastEnvidoPointsMano/Pie`, `envidoCallsInRound`)
sobrevive hasta el siguiente `onRoundStarted`, por lo que está disponible en `SCORE_CHANGED`.
`MatchFinishedEvent` cae en default → OTHER y es ignorado por la policy.

**Fix aplicado (2026-05-14):** los tres checks fueron movidos a `resolveScoreAchievements` (rama
`SCORE_CHANGED`). Logros afectados, con sus códigos actuales:

- `WIN_SET_AS_PIE_WITH_0_MANO_BUSTS_ON_ENVIDO_AT_2_2`
- `WIN_SET_AS_MANO_WITH_33_VIA_FALTA_ENVIDO_AT_2_2`
- `WIN_SET_THREE_ZERO_VIA_REAL_OR_FALTA_ENVIDO`

## Que el ganador coincida no alcanza (2026-12-28)

El guard `winnerSeat == lastEnvidoWinnerSeat` no prueba que los puntos vengan del envido: el mismo
jugador puede ganar el envido, dejar el set 2-2 y cerrar la ronda por truco, cartas o mazo. Con
0-2, el mano gana el envido (2-2) y se pasa por un truco querido; con 1-2, la falta envido suma 1
(2-2) y el mano gana la ronda por cartas. En los dos casos el `previousScore` es 2-2 y se otorgaba
el logro sin corresponder. `isScoreChangedByEnvido()` lo descarta.

## 33 y 0 sin empate (2026-12-28)

Los logros de 33 de mano y 0 de pie exigían que **ambos** tuvieran esos tantos: 1 en 5.077 y 1 en
16.155 repartos, además del 2-2 y el envido querido. Ahora sólo cuentan los tantos de quien
desbloquea: 1 en 65 y 1 en 91 repartos, sin contar la posición. **El 2-2 se mantiene a propósito.**
La migración `V28` renombra los códigos ya desbloqueados.
