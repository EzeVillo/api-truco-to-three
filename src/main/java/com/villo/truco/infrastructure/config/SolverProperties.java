package com.villo.truco.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "truco.solver")
public class SolverProperties {

  private String bookPath = "solver.bin";

  public String getBookPath() {

    return bookPath;
  }

  public void setBookPath(String bookPath) {

    this.bookPath = bookPath;
  }

}
