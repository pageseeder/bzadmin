package org.pageseeder.bzadmin.xslt;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

/**
 * Where a stylesheet comes from, without disclosing where the application is installed: a code and
 * a path relative to it.
 *
 * <ul>
 *   <li><code>webinf</code>: in <code>WEB-INF</code>, relative to it: the XSLT folder
 *     (<code>xslt/html/a.xsl</code>), a classpath folder (<code>classes/META-INF/berlioz/…</code>)
 *     or the entry of a JAR (<code>lib/x.jar!/META-INF/berlioz/…</code>);</li>
 *   <li><code>jar</code>: the entry of a JAR elsewhere, with its file name
 *     (<code>x.jar!/META-INF/berlioz/…</code>);</li>
 *   <li><code>classpath</code>: a classpath folder elsewhere, the resource name
 *     (<code>META-INF/berlioz/…</code>);</li>
 *   <li><code>other</code>: the file name only.</li>
 * </ul>
 *
 * <p>Displayed as <code>[webinf]/</code> + path, <code>classpath:</code> + path, or the path, like
 * the folders of the logging configuration.
 */
final class XsltOrigin {

  static final String WEBINF = "webinf";
  static final String JAR = "jar";
  static final String CLASSPATH = "classpath";
  static final String OTHER = "other";

  /** The code of the origin. */
  final String code;

  /** The path relative to the origin. */
  final String path;

  private XsltOrigin(String code, String path) {
    this.code = code;
    this.path = path;
  }

  /**
   * @return the origin and path as displayed.
   */
  String displayed() {
    if (WEBINF.equals(this.code)) return "[webinf]/" + this.path;
    if (CLASSPATH.equals(this.code)) return "classpath:" + this.path;
    return this.path;
  }

  @Override
  public String toString() {
    return displayed();
  }

  /**
   * Returns the origin of a stylesheet.
   *
   * @param url              The URL of the stylesheet (<code>file:</code> or <code>jar:file:</code>).
   * @param folder           The real path of the XSLT folder.
   * @param webinf           The real path of <code>WEB-INF</code>.
   * @param classpathFolders The real paths of the classpath folders the stylesheet may be in.
   *
   * @return its origin.
   */
  static XsltOrigin of(URL url, Path folder, Path webinf, Collection<Path> classpathFolders) {
    String uri = url.toString();
    int separator = uri.indexOf("!/");
    if (uri.regionMatches(true, 0, "jar:", 0, 4) && separator > 0) {
      String entry = decode(uri.substring(separator + 2));
      Path jar = toRealPath(uri.substring(4, separator));
      if (jar == null) return new XsltOrigin(OTHER, entry.substring(entry.lastIndexOf('/') + 1));
      if (jar.startsWith(webinf)) return new XsltOrigin(WEBINF, relative(webinf, jar) + "!/" + entry);
      return new XsltOrigin(JAR, jar.getFileName() + "!/" + entry);
    }
    Path file = toRealPath(uri);
    if (file == null) return new XsltOrigin(OTHER, decode(uri.substring(uri.lastIndexOf('/') + 1)));
    if (file.startsWith(folder)) return new XsltOrigin(WEBINF, "xslt/" + relative(folder, file));
    for (Path classpathFolder : classpathFolders) {
      if (file.startsWith(classpathFolder)) {
        if (classpathFolder.startsWith(webinf)) return new XsltOrigin(WEBINF, relative(webinf, file));
        return new XsltOrigin(CLASSPATH, relative(classpathFolder, file));
      }
    }
    return new XsltOrigin(OTHER, String.valueOf(file.getFileName()));
  }

  /**
   * @param url      The URL of a classpath resource in a folder.
   * @param resource Its resource name.
   *
   * @return the real path of the classpath folder, or <code>null</code>.
   */
  static @Nullable Path classpathFolder(URL url, String resource) {
    Path folder = toRealPath(url.toString());
    for (int i = Paths.get(resource).getNameCount(); i > 0 && folder != null; i--) {
      folder = folder.getParent();
    }
    return folder;
  }

  /**
   * @return the real path of a folder, or its normalized absolute path if it does not exist.
   */
  static Path realPath(Path path) {
    Path absolute = path.toAbsolutePath().normalize();
    try {
      return Files.exists(absolute) ? absolute.toRealPath() : absolute;
    } catch (IOException ex) {
      return absolute;
    }
  }

  private static String relative(Path base, Path path) {
    return base.relativize(path).toString().replace('\\', '/');
  }

  private static @Nullable Path toRealPath(String uri) {
    if (!uri.toLowerCase(Locale.ROOT).startsWith("file:")) return null;
    try {
      return realPath(Paths.get(new URI(uri)));
    } catch (URISyntaxException | IllegalArgumentException ex) {
      return null;
    }
  }

  private static String decode(String path) {
    try {
      String decoded = new URI(path).getPath();
      return decoded != null ? decoded : path;
    } catch (URISyntaxException | IllegalArgumentException ex) {
      return path;
    }
  }

}
