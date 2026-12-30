package com.villo.truco.social.application.services;

import com.villo.truco.application.ports.FriendshipParticipantsPort;
import com.villo.truco.auth.domain.ports.UserQueryRepository;
import com.villo.truco.domain.shared.valueobjects.PlayerId;
import com.villo.truco.social.domain.ports.FriendshipQueryRepository;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class SocialFriendshipParticipantsSupport implements FriendshipParticipantsPort {

  private final FriendshipQueryRepository friendshipQueryRepository;
  private final UserQueryRepository userQueryRepository;

  public SocialFriendshipParticipantsSupport(
      final FriendshipQueryRepository friendshipQueryRepository,
      final UserQueryRepository userQueryRepository) {

    this.friendshipQueryRepository = Objects.requireNonNull(friendshipQueryRepository);
    this.userQueryRepository = Objects.requireNonNull(userQueryRepository);
  }

  @Override
  public Optional<AcceptedFriendship> findAccepted(final String friendUsername,
      final PlayerId requesterId) {

    return this.userQueryRepository.findUserIdByUsername(friendUsername).flatMap(
        friendId -> this.friendshipQueryRepository.findAcceptedByPlayers(requesterId, friendId)).map(
        friendship -> new AcceptedFriendship(friendship.getId().value().toString(),
            List.of(friendship.getRequesterId(), friendship.getAddresseeId())));
  }

}
