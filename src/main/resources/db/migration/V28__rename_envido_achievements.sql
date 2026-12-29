-- Los logros de 33 y 0 de envido dejan de exigir que ambos jugadores empaten: ahora sólo importan
-- los tantos de quien lo desbloquea. Quien ya los tenía los conserva con el código nuevo.

UPDATE player_achievements
SET achievement_code = 'WIN_SET_AS_PIE_WITH_0_MANO_BUSTS_ON_ENVIDO_AT_2_2'
WHERE achievement_code = 'WIN_SET_AS_PIE_MANO_BUSTS_ON_ENVIDO_WITH_0_0_AT_2_2';

UPDATE player_achievements
SET achievement_code = 'WIN_SET_AS_MANO_WITH_33_VIA_FALTA_ENVIDO_AT_2_2'
WHERE achievement_code = 'WIN_SET_AS_MANO_VIA_FALTA_ENVIDO_WITH_33_33_AT_2_2';
