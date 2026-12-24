package org.forpdi.core.user.authz;

import java.io.IOException;

import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.forpdi.core.jobs.InternalTaskKey;
import org.forpdi.core.user.auth.UserSession;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.InterceptionException;
import br.com.caelum.vraptor.Intercepts;
import br.com.caelum.vraptor.Result;
import br.com.caelum.vraptor.boilerplate.bean.Response;
import br.com.caelum.vraptor.controller.ControllerMethod;
import br.com.caelum.vraptor.core.InterceptorStack;
import br.com.caelum.vraptor.interceptor.Interceptor;
import br.com.caelum.vraptor.serialization.gson.GsonSerializerBuilder;

@Intercepts
public class PermissionInterceptor implements Interceptor {

	private static final Logger LOG = Logger.getLogger(PermissionInterceptor.class);

	@Inject private HttpServletRequest request;
	@Inject private Result result;
	@Inject private HttpServletResponse response;
	@Inject private GsonSerializerBuilder gsonBuilder;
	@Inject private UserSession session;
	
	private void unauthorized() {
		this.response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
		this.response.setContentType("application/json");
		try {
			gsonBuilder.create().toJson(
				new Response<Object>(false, "Você não tem permissão para acessar este recurso.",
					"401 Acesso não autorizado.", null), this.response.getWriter());
			this.response.getWriter().close();
		} catch (IOException ex) {}
		this.result.nothing();
	}

	@Override
	public void intercept(InterceptorStack stack, ControllerMethod method, Object controllerInstance)
			throws InterceptionException {
		if (this.isAllowed(method)) {
			stack.next(method, controllerInstance);
		} else {
			this.unauthorized();
		}
	}

	private boolean isAllowed(ControllerMethod method) {
		if (method.containsAnnotation(InternalTask.class)) {
			return InternalTaskKey.matches(this.request.getHeader(InternalTaskKey.HEADER));
		}
		Permissioned ann = method.getMethod().getAnnotation(Permissioned.class);
		if (ann == null) {
			LOG.errorf("Acesso negado: %s não define @Permissioned nem @PublicAccess.", method.getMethod());
			return false;
		}
		if (!this.session.isLogged()) {
			return false;
		}
		if (this.session.getAccessLevel() >= ann.value().getLevel()) {
			return true;
		}
		for (Class<? extends Permission> permission : ann.permissions()) {
			if (this.session.getPermissions().contains(permission.getCanonicalName())) {
				return true;
			}
		}
		return false;
	}

	/** Todo endpoint passa por aqui, exceto os que são públicos de forma explícita. */
	@Override
	public boolean accepts(ControllerMethod method) {
		return !method.containsAnnotation(PublicAccess.class);
	}

}
