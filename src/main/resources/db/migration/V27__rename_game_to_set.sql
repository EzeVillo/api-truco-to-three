-- Un "game" (partida a 3 puntos dentro de un match) pasa a llamarse "set" en todo el sistema.
-- match_action_log conserva sus JSON históricos: schema_version distingue los nombres de cada época.

ALTER TABLE matches RENAME COLUMN games_to_win TO sets_to_win;
ALTER TABLE matches RENAME COLUMN games_won_player_one TO sets_won_player_one;
ALTER TABLE matches RENAME COLUMN games_won_player_two TO sets_won_player_two;
ALTER TABLE matches RENAME COLUMN game_number TO set_number;
ALTER TABLE matches RENAME COLUMN first_mano_of_game TO first_mano_of_set;

ALTER TABLE rematch_sessions RENAME COLUMN games_to_win TO sets_to_win;
ALTER TABLE leagues RENAME COLUMN games_to_play TO sets_to_play;
ALTER TABLE cups RENAME COLUMN games_to_play TO sets_to_play;
ALTER TABLE match_action_log RENAME COLUMN game_number TO set_number;
ALTER TABLE player_achievements RENAME COLUMN game_number TO set_number;

-- Logros ya desbloqueados: el código es parte del contrato con el frontend.
UPDATE player_achievements
SET achievement_code = 'WIN_SET_' || substr(achievement_code, length('WIN_GAME_') + 1)
WHERE achievement_code LIKE 'WIN\_GAME\_%';

-- Seguimiento de logros de los matches en curso.
UPDATE match_achievement_trackers
SET state = (state - 'currentGameNumber')
    || jsonb_build_object('currentSetNumber', state -> 'currentGameNumber')
WHERE state ? 'currentGameNumber';

-- Historial: cada entrada guarda el resultado del match. Se conserva el orden de las entradas.
UPDATE player_match_history
SET state = jsonb_set(state, '{entries}', (
    SELECT jsonb_agg(
        (entry - 'ownGamesWon' - 'opponentGamesWon') || jsonb_build_object(
            'ownSetsWon', entry -> 'ownGamesWon',
            'opponentSetsWon', entry -> 'opponentGamesWon')
        ORDER BY position)
    FROM jsonb_array_elements(state -> 'entries') WITH ORDINALITY AS e (entry, position)))
WHERE jsonb_path_exists(state, '$.entries[*].ownGamesWon');
