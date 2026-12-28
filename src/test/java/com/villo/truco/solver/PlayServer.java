package com.villo.truco.solver;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.villo.truco.domain.model.bot.valueobjects.BotPersonality;
import com.villo.truco.infrastructure.bot.SolverBookFile;
import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.List;
import java.util.Properties;
import java.util.SplittableRandom;

/**
 * Página local para jugar contra el solver (ver {@code jugar.cmd}). Escucha solo en esta máquina y
 * lleva una única mesa. No usa el backend ni la base: lee {@code solver-output/solver.bin}.
 */
public final class PlayServer {

  private static final int PORT = 8123;
  private static final int SOLVER_LEVEL = 100;
  private static final String ADDRESS = "http://localhost:" + PORT + "/";

  private final Path assets;
  private final Path tally;
  private final PlayTable table;

  private PlayServer(final Path output) throws IOException {

    this.assets = output.resolve("juego");
    this.tally = this.assets.resolve("juegos.properties");

    final var checkpoint = read(output.resolve("checkpoint.properties"));
    final var values = new double[3][3];
    for (int mano = 0; mano < 3; mano++) {
      for (int pie = 0; pie < 3; pie++) {
        final String score = mano + "-" + pie;
        values[mano][pie] = Double.parseDouble(checkpoint.getProperty("V." + score));
      }
    }
    final var book = new SolverBookFile(output.resolve("solver.bin"));
    this.table = new PlayTable(
        new PlayPolicy((mano, pie, state) -> book.strategyFor(mano, pie, state).orElse(null),
            values),
        new UsualBot(new BotPersonality(50, 50, 50, 50, 50)),
        new SplittableRandom(new SecureRandom().nextLong()), SOLVER_LEVEL);
    this.startSet(SOLVER_LEVEL);
  }

  /** La cuenta del solver puro usa las claves sin sufijo: es la que ya existía. */
  private static String suffix(final int level) {

    return level == SOLVER_LEVEL ? "" : "." + level;
  }

  private List<String> startSet(final int level) throws IOException {

    final var sets = Files.exists(this.tally) ? read(this.tally) : new Properties();
    return this.table.startSet(level,
        Integer.parseInt(sets.getProperty("vos" + suffix(level), "0")),
        Integer.parseInt(sets.getProperty("solver" + suffix(level), "0")));
  }

  public static void main(final String[] args) throws IOException {

    final boolean open = !List.of(args).contains("--sin-abrir");
    final HttpServer server;
    try {
      server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 0);
    } catch (final BindException e) {
      System.out.println("Ya hay algo usando " + ADDRESS + ". Si es el juego, seguí en esa página.");
      openBrowser(open);
      return;
    }
    System.out.println("Abriendo las estrategias...");
    final var game = new PlayServer(Path.of("solver-output"));
    server.createContext("/", game::handle);
    server.start();
    System.out.println("Listo: " + ADDRESS + "  (para cerrar el juego, cerrá esta ventana)");
    openBrowser(open);
  }

  private static void openBrowser(final boolean open) throws IOException {

    if (open && java.awt.Desktop.isDesktopSupported()) {
      java.awt.Desktop.getDesktop().browse(URI.create(ADDRESS));
    }
  }

  private static Properties read(final Path file) throws IOException {

    final var properties = new Properties();
    try (var in = Files.newInputStream(file)) {
      properties.load(in);
    }
    return properties;
  }

  private void handle(final HttpExchange exchange) throws IOException {

    try (exchange) {
      final String request = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
      switch (request) {
        case "GET /" -> this.sendPage(exchange);
        case "GET /estado" -> this.sendViews(exchange, List.of(this.currentView()));
        case "POST /jugar", "POST /seguir", "POST /nivel" -> this.move(exchange, request);
        default -> this.sendAsset(exchange, request);
      }
    }
  }

  private synchronized String currentView() {

    return this.table.lastView();
  }

  private void move(final HttpExchange exchange, final String request) throws IOException {

    // Otra página abierta en el navegador podría mandar un POST: solo vale el de la propia.
    final String origin = exchange.getRequestHeaders().getFirst("Origin");
    if (origin == null || !origin.equals("http://" + exchange.getRequestHeaders().getFirst("Host"))) {
      send(exchange, 403, "text/plain", "Origen no permitido".getBytes(StandardCharsets.UTF_8));
      return;
    }
    final List<String> views;
    synchronized (this) {
      try {
        final String query = exchange.getRequestURI().getQuery();
        views = switch (request) {
          case "POST /jugar" -> this.table.play(Integer.parseInt(query));
          case "POST /nivel" -> this.startSet(Integer.parseInt(query));
          default -> this.table.nextRound();
        };
      } catch (final IllegalArgumentException | IllegalStateException e) {
        send(exchange, 409, "text/plain", e.getMessage().getBytes(StandardCharsets.UTF_8));
        return;
      }
      if (!this.table.roundInProgress()) {
        this.saveTally();
      }
    }
    this.sendViews(exchange, views);
  }

  private void saveTally() throws IOException {

    final var sets = Files.exists(this.tally) ? read(this.tally) : new Properties();
    final String suffix = suffix(this.table.level());
    sets.setProperty("vos" + suffix, String.valueOf(this.table.setsWonByHuman()));
    sets.setProperty("solver" + suffix, String.valueOf(this.table.setsWonBySolver()));
    try (var out = Files.newOutputStream(this.tally)) {
      sets.store(out, "Sets ganados");
    }
  }

  private void sendViews(final HttpExchange exchange, final List<String> views)
      throws IOException {

    send(exchange, 200, "application/json",
        ("[" + String.join(",", views) + "]").getBytes(StandardCharsets.UTF_8));
  }

  private void sendPage(final HttpExchange exchange) throws IOException {

    send(exchange, 200, "text/html; charset=utf-8",
        Files.readAllBytes(Path.of("src/test/resources/solver/jugar.html")));
  }

  private void sendAsset(final HttpExchange exchange, final String request) throws IOException {

    if (request.matches("GET /(cartas/[a-z0-9_]+\\.webp|voces/[a-z-]+\\.mp3)")) {
      final var file = this.assets.resolve(request.substring("GET /".length()));
      if (Files.exists(file)) {
        exchange.getResponseHeaders().set("Cache-Control", "max-age=86400");
        send(exchange, 200, request.endsWith("webp") ? "image/webp" : "audio/mpeg",
            Files.readAllBytes(file));
        return;
      }
    }
    send(exchange, 404, "text/plain", "No existe".getBytes(StandardCharsets.UTF_8));
  }

  private static void send(final HttpExchange exchange, final int status, final String type,
      final byte[] body) throws IOException {

    exchange.getResponseHeaders().set("Content-Type", type);
    exchange.sendResponseHeaders(status, body.length);
    exchange.getResponseBody().write(body);
  }

}
