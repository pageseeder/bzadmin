package org.pageseeder.bzadmin.access;

import javax.servlet.ServletContext;

import org.jspecify.annotations.Nullable;

/**
 * The access that {@link AdminFilter} allowed for a request, as the request attribute
 * {@link #ATTRIBUTE}.
 *
 * <p>Only the filter creates it, so its presence means that the filter processed the request.
 * It also holds the servlet context of the request, which Berlioz generators cannot reach, for
 * the generators that report the deployment ({@link AdminGuard#context}), and what the request
 * shows of its forwarding ({@link AdminGuard#forwarding}).
 *
 * @author Christophe Lauret
 * @version 0.14.2
 */
public final class AdminVerdict {

  /** The name of the request attribute holding the verdict. */
  public static final String ATTRIBUTE = "org.pageseeder.bzadmin.access.AdminVerdict";

  private final AdminAccess granted;

  private final AdminAccess access;

  private final @Nullable ServletContext context;

  private final @Nullable ClientForwarding forwarding;

  AdminVerdict(AdminAccess access) {
    this(access, null, null);
  }

  AdminVerdict(AdminAccess granted, @Nullable AccessCeiling ceiling, @Nullable ServletContext context) {
    this(granted, ceiling, context, null);
  }

  /**
   * @param granted The access granted by the host.
   * @param ceiling The ceiling of {@link AccessCeiling#PROPERTY}, {@code null} when it could not be
   *                read (the guard applies it when the generator runs).
   * @param context The servlet context of the request.
   * @param forwarding What the request shows of its forwarding.
   */
  AdminVerdict(AdminAccess granted, @Nullable AccessCeiling ceiling, @Nullable ServletContext context,
      @Nullable ClientForwarding forwarding) {
    this.granted = granted;
    this.access = ceiling != null ? ceiling.cap(granted) : granted;
    this.context = context;
    this.forwarding = forwarding;
  }

  /**
   * @return the servlet context of the request, if the filter provided it.
   */
  @Nullable ServletContext context() {
    return this.context;
  }

  /**
   * @return what the request shows of its forwarding, if the filter provided it.
   */
  @Nullable ClientForwarding forwarding() {
    return this.forwarding;
  }

  /**
   * @return the access granted by the host, before the ceiling ({@link AccessCeiling}).
   */
  AdminAccess granted() {
    return this.granted;
  }

  /**
   * @return the access allowed: the access granted by the host, within the ceiling.
   */
  public AdminAccess access() {
    return this.access;
  }

  /**
   * @param permission The permission to check.
   * @return whether the filter allowed the request with that permission.
   */
  public boolean allows(AdminPermission permission) {
    return this.access.has(permission);
  }

}
