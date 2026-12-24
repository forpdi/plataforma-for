package org.forpdi.system.factory;

import java.io.File;
import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

import javax.xml.parsers.DocumentBuilderFactory;

import org.forpdi.core.tenancy.TenantAwareDAO;
import org.forpdi.system.SecurityFilter;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.service.spi.ServiceRegistryImplementor;
import org.junit.Assert;
import org.junit.Test;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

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

	@Test
	public void registraAsConferenciasDeLeituraEGravacao() {
		EventListenerRegistry registro = Mockito.mock(EventListenerRegistry.class);
		ServiceRegistryImplementor servicos = Mockito.mock(ServiceRegistryImplementor.class);
		Mockito.when(servicos.getService(EventListenerRegistry.class)).thenReturn(registro);
		SessionFactoryImplementor factory = Mockito.mock(SessionFactoryImplementor.class);
		Mockito.when(factory.getServiceRegistry()).thenReturn(servicos);

		ApplicationSetup.registerListeners(factory);

		Set<String> registrados = new TreeSet<>();
		for (Invocation chamada : Mockito.mockingDetails(registro).getInvocations()) {
			registrados.add(((EventType<?>) chamada.getArgument(0)).eventName() + " "
					+ chamada.getArgument(1).getClass().getSimpleName());
		}
		Assert.assertEquals(new TreeSet<>(Arrays.asList("post-load TenantLoadListener", "pre-insert TenantWriteListener",
				"pre-update TenantWriteListener", "pre-delete TenantWriteListener", "pre-insert SafeLinkListener",
				"pre-update SafeLinkListener")), registrados);
	}

	/** O filtro precisa cobrir tudo e estar no web.xml para rodar antes do VRaptor. */
	@Test
	public void filtroDeSegurancaCobreTodosOsEnderecos() throws Exception {
		Document webXml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(new File("src/main/webapp/WEB-INF/web.xml"));
		Element mapeamento = (Element) webXml.getElementsByTagName("filter-mapping").item(0);
		Assert.assertEquals("SecurityFilter",
				mapeamento.getElementsByTagName("filter-name").item(0).getTextContent().trim());
		Assert.assertEquals("/*", mapeamento.getElementsByTagName("url-pattern").item(0).getTextContent().trim());
		Assert.assertEquals(SecurityFilter.class.getName(),
				webXml.getElementsByTagName("filter-class").item(0).getTextContent().trim());
	}
}
