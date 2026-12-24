package org.forpdi.core.user.authz;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Libera um endpoint para quem não está autenticado. Sem esta anotação e sem
 * {@link Permissioned}, o acesso é negado.
 */
@Target({ ElementType.METHOD })
@Retention(RetentionPolicy.RUNTIME)
public @interface PublicAccess {
}
