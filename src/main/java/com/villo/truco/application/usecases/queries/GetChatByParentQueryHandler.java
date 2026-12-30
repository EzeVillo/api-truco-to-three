package com.villo.truco.application.usecases.queries;

import com.villo.truco.application.assemblers.ChatMessagesDTOAssembler;
import com.villo.truco.application.dto.ChatMessagesDTO;
import com.villo.truco.application.exceptions.ChatNotFoundException;
import com.villo.truco.application.ports.PublicActorResolver;
import com.villo.truco.application.ports.in.GetChatByParentUseCase;
import com.villo.truco.application.queries.GetChatByParentQuery;
import com.villo.truco.application.usecases.commands.FriendshipChatOpener;
import com.villo.truco.domain.model.chat.Chat;
import com.villo.truco.domain.model.chat.valueobjects.ChatParentType;
import com.villo.truco.domain.ports.ChatQueryRepository;
import java.time.Instant;
import java.util.Objects;

public final class GetChatByParentQueryHandler implements GetChatByParentUseCase {

  private final ChatQueryRepository chatQueryRepository;
  private final FriendshipChatOpener friendshipChatOpener;
  private final ChatMessagesDTOAssembler dtoAssembler;

  public GetChatByParentQueryHandler(final ChatQueryRepository chatQueryRepository,
      final FriendshipChatOpener friendshipChatOpener,
      final PublicActorResolver publicActorResolver) {

    this.chatQueryRepository = Objects.requireNonNull(chatQueryRepository);
    this.friendshipChatOpener = Objects.requireNonNull(friendshipChatOpener);
    this.dtoAssembler = new ChatMessagesDTOAssembler(publicActorResolver);
  }

  @Override
  public ChatMessagesDTO handle(final GetChatByParentQuery query) {

    final var chat = this.findChat(query);

    chat.validateParticipant(query.requestingPlayer());

    return this.dtoAssembler.toDto(chat.toReadView(), query.requestingPlayer(),
        chat.sendStateFor(query.requestingPlayer(), Instant.now()));
  }

  private Chat findChat(final GetChatByParentQuery query) {

    if (query.parentType() == ChatParentType.FRIENDSHIP) {
      return this.friendshipChatOpener.open(query.parentId(), query.requestingPlayer());
    }
    return this.chatQueryRepository.findByParentTypeAndParentId(query.parentType(),
            query.parentId())
        .orElseThrow(() -> new ChatNotFoundException(query.parentType(), query.parentId()));
  }

}
