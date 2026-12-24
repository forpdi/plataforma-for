package org.forpdi.system.factory;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Specializes;

import org.forpdi.core.properties.SystemConfigs;

import br.com.caelum.vraptor.config.ApplicationConfiguration;

@Specializes
@ApplicationScoped
public class ApplicationConfig extends ApplicationConfiguration {

	public static final String ENV = SystemConfigs.getConfig("sys.env");
	public static final String URL = SystemConfigs.getConfig("sys.baseurl");
	
	public static final boolean FEEDBACK_TO_EMAIL =
		"true".equals(SystemConfigs.getConfig("sys.feedback-to-email"))
		&& "production".equals(ENV)
	;
	public static final String FEEDBACK_EMAIL = SystemConfigs.getConfig("sys.feedback-email");
	
	public ApplicationConfig() {
		super(null);
	}
	
	@Override
	public String getApplicationPath() {
		return URL.replaceAll("/$", "");
	}

}
