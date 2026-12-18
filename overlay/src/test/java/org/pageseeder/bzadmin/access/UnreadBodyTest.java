package org.pageseeder.bzadmin.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import javax.servlet.ReadListener;
import javax.servlet.ServletInputStream;
import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The body of a refused request is discarded only when its length is known and within the limit.
 */
final class UnreadBodyTest {

  @ParameterizedTest
  @ValueSource(ints = {1, 62, 8192, 8193, UnreadBody.LIMIT})
  void discardsABodyWithinTheLimit(int length) {
    AtomicInteger consumed = new AtomicInteger();
    HttpServletRequest request = request(length, () -> counting(new ByteArrayInputStream(new byte[length]), consumed));
    assertEquals(length, UnreadBody.discard(request));
    assertEquals(length, consumed.get());
  }

  /**
   * Beyond the limit, or of unknown length (chunked), the container closes the connection as before.
   */
  @ParameterizedTest
  @ValueSource(longs = {UnreadBody.LIMIT + 1, 10L * 1024 * 1024, -1, 0})
  void leavesOtherBodies(long length) {
    AtomicBoolean opened = new AtomicBoolean();
    HttpServletRequest request = request(length, () -> {
      opened.set(true);
      return counting(new ByteArrayInputStream(new byte[0]), new AtomicInteger());
    });
    assertEquals(0, UnreadBody.discard(request));
    assertFalse(opened.get());
  }

  /**
   * No more than the declared length, even when the stream has more.
   */
  @Test
  void readsNoMoreThanTheDeclaredLength() {
    AtomicInteger consumed = new AtomicInteger();
    HttpServletRequest request = request(100, () -> counting(new ByteArrayInputStream(new byte[1000]), consumed));
    assertEquals(100, UnreadBody.discard(request));
    assertEquals(100, consumed.get());
  }

  @Test
  void stopsWhenTheClientStopsSending() {
    HttpServletRequest request = request(62, () -> counting(new ByteArrayInputStream(new byte[10]), new AtomicInteger()));
    assertEquals(10, UnreadBody.discard(request));
  }

  @Test
  void stopsWhenTheConnectionFails() {
    HttpServletRequest request = request(62, () -> counting(new InputStream() {
      private int count;
      @Override
      public int read() throws IOException {
        if (this.count == 20) throw new IOException("Connection reset");
        this.count++;
        return 0;
      }
    }, new AtomicInteger()));
    assertEquals(20, UnreadBody.discard(request));
  }

  /**
   * Already read with a reader: the container does not give the stream.
   */
  @Test
  void ignoresABodyReadWithAReader() {
    HttpServletRequest request = request(62, () -> {
      throw new IllegalStateException("getReader() has already been called");
    });
    assertEquals(0, UnreadBody.discard(request));
  }

  private interface Body {
    ServletInputStream open();
  }

  private static HttpServletRequest request(long length, Body body) {
    return (HttpServletRequest) Proxy.newProxyInstance(UnreadBodyTest.class.getClassLoader(),
        new Class<?>[]{HttpServletRequest.class}, (proxy, method, args) -> {
          switch (method.getName()) {
            case "getContentLengthLong": return length;
            case "getInputStream": return body.open();
            default: throw new UnsupportedOperationException(method.getName());
          }
        });
  }

  /**
   * @return a servlet input stream over the given one, counting the bytes read.
   */
  private static ServletInputStream counting(InputStream in, AtomicInteger consumed) {
    return new ServletInputStream() {
      private boolean finished;

      @Override
      public int read() throws IOException {
        int b = in.read();
        if (b < 0) this.finished = true;
        else consumed.incrementAndGet();
        return b;
      }

      @Override
      public int read(byte[] buffer, int offset, int length) throws IOException {
        int n = 0;
        while (n < length) {
          int b;
          try {
            b = read();
          } catch (IOException ex) {
            // What was read before the failure, then the failure on the next read
            if (n > 0) return n;
            throw ex;
          }
          if (b < 0) return n == 0 ? -1 : n;
          buffer[offset + n++] = (byte) b;
        }
        return n;
      }

      @Override
      public boolean isFinished() {
        return this.finished;
      }

      @Override
      public boolean isReady() {
        return true;
      }

      @Override
      public void setReadListener(ReadListener listener) {
        throw new UnsupportedOperationException();
      }
    };
  }

}
