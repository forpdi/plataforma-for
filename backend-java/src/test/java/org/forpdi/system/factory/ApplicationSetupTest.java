package org.forpdi.system.factory;

import java.util.Collections;

import org.forpdi.core.tenancy.TenantAwareDAO;
import org.junit.Assert;
import org.junit.Test;
import org.mockito.Mockito;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;

public class ApplicationSetupTest {

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static BeanManager comDao(Class<?> tipo) {
		Bean bean = Mockito.mock(Bean.class);
		Mockito.when(bean.getBeanClass()).thenReturn(tipo);
		BeanManager beans = Mockito.mock(BeanManager.class);
		Mockito.doReturn(Collections.singleton(bean)).when(beans).getBeans(HibernateDAO.class);
		Mockito.doReturn(bean).when(beans).resolve(Mockito.anySet());
		return beans;
	}

	@Test
	public void soIniciaComOIsolamentoEntreInstituicoesAtivo() {
		ApplicationSetup.requireTenantIsolation(comDao(TenantAwareDAO.class));
		Assert.assertThrows(IllegalStateException.class,
				() -> ApplicationSetup.requireTenantIsolation(comDao(HibernateDAO.class)));
	}
}
