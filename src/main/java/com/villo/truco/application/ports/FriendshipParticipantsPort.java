package com.villo.truco.application.ports;

import com.villo.truco.domain.shared.valueobjects.PlayerId;
import java.util.List;
import java.util.Optional;

public interface FriendshipParticipantsPort {

  /**
   * Amistad aceptada entre {@code requesterId} y el usuario {@code friendUsername}. Vacío si el
   * usuario no existe o no son amigos.
   */
  Optional<AcceptedFriendship> findAccepted(String friendUsername, PlayerId requesterId);

  record AcceptedFriendship(String friendshipId, List<PlayerId> participants) {

    public AcceptedFriendship {

      participants = List.copyOf(participants);
    }

  }

}
