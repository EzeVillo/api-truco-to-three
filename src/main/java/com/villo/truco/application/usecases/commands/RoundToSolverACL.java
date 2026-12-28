package com.villo.truco.application.usecases.commands;

import com.villo.truco.domain.model.bot.solver.RoundState;
import com.villo.truco.domain.model.bot.solver.SolverDecisionEngine;
import com.villo.truco.domain.model.bot.solver.SolverSituation;
import com.villo.truco.domain.model.match.RoundHistoryView;
import com.villo.truco.domain.model.match.valueobjects.EnvidoCall;
import com.villo.truco.domain.model.match.valueobjects.EnvidoResponse;
import com.villo.truco.domain.model.match.valueobjects.RoundAction;
import com.villo.truco.domain.model.match.valueobjects.TrucoResponse;

final class RoundToSolverACL {

  private RoundToSolverACL() {

  }

  static SolverSituation translate(final RoundHistoryView history) {

    return new SolverSituation(history.isMano() ? 0 : 1, history.myScore(), history.rivalScore(),
        history.dealtCards().stream().map(SolverDecisionEngine::codeOf).toList(),
        history.actions().stream().map(RoundToSolverACL::codeOf).toList(), history.rivalEnvido());
  }

  private static int codeOf(final RoundAction action) {

    return switch (action.type()) {
      case PLAY_CARD -> SolverDecisionEngine.codeOf(action.card());
      case FOLD -> RoundState.FOLD;
      case CALL_TRUCO -> RoundState.CALL_TRUCO;
      case CALL_ENVIDO -> switch (EnvidoCall.valueOf(action.detail())) {
        case ENVIDO -> RoundState.ENVIDO;
        case REAL_ENVIDO -> RoundState.REAL_ENVIDO;
        case FALTA_ENVIDO -> RoundState.FALTA_ENVIDO;
      };
      case RESPOND_ENVIDO -> switch (EnvidoResponse.valueOf(action.detail())) {
        case QUIERO -> RoundState.ENVIDO_QUIERO;
        case NO_QUIERO -> RoundState.ENVIDO_NO_QUIERO;
      };
      case RESPOND_TRUCO -> switch (TrucoResponse.valueOf(action.detail())) {
        case QUIERO -> RoundState.TRUCO_QUIERO;
        case NO_QUIERO -> RoundState.TRUCO_NO_QUIERO;
        case QUIERO_Y_ME_VOY_AL_MAZO -> RoundState.TRUCO_QYMVAM;
      };
    };
  }

}
