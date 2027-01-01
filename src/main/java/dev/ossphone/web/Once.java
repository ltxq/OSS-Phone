package dev.ossphone.web;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/** A web client for a question or two. Java 17, which 1.20.1 is played with, cannot close one: there it goes by itself. */
public final class Once implements AutoCloseable {
   private final HttpClient client;

   public Once(HttpClient.Builder how) {
      this.client = how.build();
   }

   public <T> HttpResponse<T> send(HttpRequest ask, HttpResponse.BodyHandler<T> to) throws IOException, InterruptedException {
      return this.client.send(ask, to);
   }

   @Override
   public void close() {
      //? if >=1.21 {
      this.client.close();
      //?}
   }
}
