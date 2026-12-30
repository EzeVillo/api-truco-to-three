package com.villo.truco.application.usecases.commands;

import com.villo.truco.application.commands.SendMessageToParentCommand;
import com.villo.truco.application.dto.ChatSendStateDTO;
import com.villo.truco.application.dto.SendMessageResultDTO;
import com.villo.truco.application.exceptions.ChatNotFoundException;
import com.villo.truco.application.ports.in.SendMessageToParentUseCase;
import com.villo.truco.domain.model.chat.Chat;
import com.villo.truco.domain.model.chat.valueobjects.ChatParentType;
import com.villo.truco.domain.ports.ChatEventNotifier;
import com.villo.truco.domain.ports.ChatQueryRepository;
import com.villo.truco.domain.ports.ChatRepository;
import java.time.Instant;
import java.util.Objects;

public final class SendMessageToParentCommandHandler implements SendMessageToParentUseCase {

  private final ChatQueryRepository chatQueryRepository;
  private final ChatRepository chatRepository;
  private final ChatEventNotifier chatEventNotifier;
  private final FriendshipChatOpener friendshipChatOpener;

  public SendMessageToParentCommandHandler(final ChatQueryRepository chatQueryRepository,
      final ChatRepository chatRepository, final ChatEventNotifier chatEventNotifier,
      final FriendshipChatOpener friendshipChatOpener) {

    this.chatQueryRepository = Objects.requireNonNull(chatQueryRepository);
    this.chatRepository = Objects.requireNonNull(chatRepository);
    this.chatEventNotifier = Objects.requireNonNull(chatEventNotifier);
    this.friendshipChatOpener = Objects.requireNonNull(friendshipChatOpener);
  }

  @Override
  public SendMessageResultDTO handle(final SendMessageToParentCommand command) {

    final var chat = this.findChat(command);

    chat.sendMessage(command.playerId(), command.content());
    final var sendState = chat.sendStateFor(command.playerId(), Instant.now());
    this.chatRepository.save(chat);
    this.chatEventNotifier.publishDomainEvents(chat.getChatDomainEvents());
    chat.clearDomainEvents();

    return new SendMessageResultDTO(chat.getId().value().toString(),
        new ChatSendStateDTO(sendState.canSendNow(), sendState.nextMessageAllowedAt()));
  }

  private Chat findChat(final SendMessageToParentCommand command) {

    if (command.parentType() == ChatParentType.FRIENDSHIP) {
      return this.friendshipChatOpener.open(command.parentId(), command.playerId());
    }
    return this.chatQueryRepository.findByParentTypeAndParentId(command.parentType(),
            command.parentId())
        .orElseThrow(() -> new ChatNotFoundException(command.parentType(), command.parentId()));
  }

}
