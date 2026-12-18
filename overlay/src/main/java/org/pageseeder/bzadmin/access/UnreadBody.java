package org.pageseeder.bzadmin.access;

import java.io.IOException;
import java.io.InputStream;

import javax.servlet.http.HttpServletRequest;

/**
 * Reads and discards the body of a request refused before it was read, so that the container can send the
 * refusal and keep the connection.
 *
 * <p>Jetty 12 sends a response without reading the body of the request, then closes the connection when the
 * body has not arrived yet; a body that arrives after resets the connection, which can discard the response
 * before the client reads it. Jetty 10 and Tomcat read the remaining body themselves before completing the
 * response. A client that sends the headers and the body separately, as Java's HTTP client does, then gets
 * no response instead of the refusal.
 *
 * <p>Only a body of known length up to {@link #LIMIT} is read, a bounded amount of work for any client: the
 * container closes the connection after a larger body, or one of unknown length (chunked), as before.
 *
 * @author Christophe Lauret
 * @version 0.14.3
 */
final class UnreadBody {

  /** The largest body read: far more than the forms of the admin pages. */
  static final int LIMIT = 64 * 1024;

  private UnreadBody() {
  }

  /**
   * Reads and discards the body of the request when its length is known and at most {@link #LIMIT}. Nothing
   * is read when the body was already read as parameters or with a reader, and a client that stops sending
   * ends the read without error.
   *
   * @param req The request to refuse.
   * @return the number of bytes discarded.
   */
  static long discard(HttpServletRequest req) {
    long length = req.getContentLengthLong();
    if (length <= 0 || length > LIMIT) return 0;
    long discarded = 0;
    try {
      InputStream in = req.getInputStream();
      byte[] buffer = new byte[(int) Math.min(length, 8192)];
      int read;
      while (discarded < length && (read = in.read(buffer, 0, (int) Math.min(buffer.length, length - discarded))) >= 0) {
        discarded += read;
      }
    } catch (IllegalStateException ex) {
      // Already read with getReader(): nothing left to discard here
    } catch (IOException ex) {
      // The client stopped sending, or closed the connection
    }
    return discarded;
  }

}
