package org.forpdi.system.factory;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Handler;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

import javax.xml.parsers.DocumentBuilderFactory;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.tenancy.TenantAwareDAO;
import org.forpdi.core.user.User;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.Percentage;
import org.forpdi.planning.fields.budget.BudgetElement;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.Structure;
import org.forpdi.system.Archive;
import org.forpdi.system.SecurityFilter;
import org.forpdi.testes.BancoDeTeste;
import org.forpdi.testes.Massa;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.EventType;
import org.hibernate.service.spi.ServiceRegistryImplementor;
import org.forrisco.core.process.Process;
import org.forrisco.core.process.ProcessUnit;
import org.junit.Assert;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.AdditionalAnswers;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.factory.SessionFactoryProducer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.BeforeDestroyed;
import jakarta.enterprise.context.Initialized;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.servlet.ServletContext;

public class ApplicationSetupTest {

	@Rule
	public BancoDeTeste banco = new BancoDeTeste();
	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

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
		ServiceRegistryImplementor servicos = servicosCom(registro);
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

	/** Prepara os dados das versões anteriores: senhas, instituições e arquivos. */
	@Test
	public void inicializacaoAtualizaOsDadosAntigos() throws Exception {
		Company a = banco.salvar(instituicao());
		User ana = new User();
		ana.setName("Ana");
		ana.setEmail("ana@a.edu.br");
		ana.setPassword("hash antigo");
		ana.setPasswordCompany(null);
		ana.setPicture("/upload/imageicon-5");
		CompanyUser vinculo = new CompanyUser();
		vinculo.setUser(banco.salvar(ana));
		vinculo.setCompany(a);
		banco.salvar(vinculo);
		Archive antigo = new Archive();
		antigo.setName("contrato.pdf");
		banco.salvar(antigo);
		File publica = pasta.newFolder("publica");
		Files.write(new File(publica, "contrato.pdf").toPath(), new byte[] { 1 });
		Files.write(new File(publica, "imageicon-5").toPath(), new byte[] { 1 });
		Process processo = new Process();
		processo.setName("Processo");
		processo.setObjective("Objetivo");
		processo.setCompany(a);
		processo.setFileLink("https://a.edu.br/forpdi/api/file/" + antigo.getId());
		banco.salvar(processo);
		Structure deOutra = new Massa(banco, banco.salvar(instituicao()), ana).um(Structure.class);
		Plan plano = new Massa(banco, a, ana).com("Plan.structure", deOutra).um(Plan.class);
		AttributeInstance porcentagem = new Massa(banco, a, ana).com("Attribute.type", Percentage.class.getCanonicalName())
				.com("AttributeInstance.value", "5%").com("AttributeInstance.valueAsNumber", 0.05).um(AttributeInstance.class);
		BudgetElement elemento = new BudgetElement();
		elemento.setSubAction("Bolsas");
		elemento.setBudgetLoa(1000);
		elemento.setBalanceAvailable(100);
		elemento.setLinkedObjects(3L);
		elemento.setCompany(a);
		banco.salvar(elemento);
		new Massa(banco, a, ana).com("ProcessUnit.process", new Massa(banco, banco.salvar(instituicao()), ana).um(Process.class)).um(ProcessUnit.class);
		List<String> avisos = new ArrayList<>();
		Handler coletor = Mockito.mock(Handler.class);
		Mockito.doAnswer(aviso -> avisos.add(new SimpleFormatter().formatMessage(aviso.getArgument(0)))).when(coletor).publish(Mockito.any());
		Logger log = Logger.getLogger(CrossedLinks.class.getName());
		log.addHandler(coletor);
		System.setProperty("store.files", pasta.newFolder("privada").getPath());
		try {
			SessionFactoryProducer factories = Mockito.mock(SessionFactoryProducer.class);
			SessionFactoryImplementor factory = Mockito.mock(SessionFactoryImplementor.class,
					AdditionalAnswers.delegatesTo(banco.factory()));
			Mockito.doReturn(servicosCom(Mockito.mock(EventListenerRegistry.class))).when(factory).getServiceRegistry();
			Mockito.when(factories.getInstance()).thenReturn(factory);
			ServletContext contexto = Mockito.mock(ServletContext.class);
			Mockito.when(contexto.getInitParameter("ARQUIVO_UPLOAD_FORPDI")).thenReturn(publica.getPath());
			ApplicationSetup setup = new ApplicationSetup(factories, comDao(TenantAwareDAO.class));
			setup.initializeAtStartup(contexto);
			setup.mover.join();
			Assert.assertEquals("Não pode atrasar a inicialização", Thread.State.TERMINATED, setup.mover.getState());
			InOrder ordem = Mockito.inOrder(contexto);
			ordem.verify(contexto).setAttribute(SecurityFilter.UPDATING, true);
			ordem.verify(contexto).removeAttribute(SecurityFilter.UPDATING);
			Assert.assertTrue(avisos.toString(), avisos.stream().anyMatch(aviso -> aviso.contains(ProcessUnit.TABLE)));
		} finally {
			log.removeHandler(coletor);
			System.clearProperty("store.files");
		}

		banco.novaRequisicao();
		Assert.assertEquals(a.getId(), banco.dao().exists(ana.getId(), User.class).getPasswordCompany());
		Assert.assertTrue(banco.dao().exists(antigo.getId(), Archive.class).getOwnerSearched());
		Assert.assertNotNull(banco.dao().exists(antigo.getId(), Archive.class).getStoredName());
		Assert.assertEquals("Só a foto continua pública", 1, publica.list().length);
		Assert.assertEquals("/upload/" + publica.list()[0], banco.dao().exists(ana.getId(), User.class).getPicture());
		Assert.assertNotEquals("imageicon-5", publica.list()[0]);
		Assert.assertEquals("https://a.edu.br/plataforma-for/api/file/" + antigo.getId(),
				banco.dao().exists(processo.getId(), Process.class).getFileLink());
		Assert.assertEquals("Saldo preso por um PDI excluído", 1000,
				banco.dao().exists(elemento.getId(), BudgetElement.class).getBalanceAvailable(), 0.001);
		Assert.assertEquals(5, banco.dao().exists(porcentagem.getId(), AttributeInstance.class).getValueAsNumber(), 0.0001);
		Assert.assertEquals("Plano com a estrutura de outra instituição", a.getId(),
				banco.dao().exists(plano.getId(), Plan.class).getStructure().getCompany().getId());
	}

	@Test
	public void desligamentoEsperaSoOLoteAtual() throws Exception {
		File publica = pasta.newFolder("publica");
		for (int i = 0; i < 401; i++) { // três lotes
			Archive antigo = new Archive();
			antigo.setName(i + ".pdf");
			banco.salvar(antigo);
			Files.write(new File(publica, antigo.getName()).toPath(), new byte[] { 1 });
		}
		System.setProperty("store.files", pasta.newFolder("privada").getPath());
		try {
			SessionFactoryProducer factories = Mockito.mock(SessionFactoryProducer.class);
			SessionFactoryImplementor factory = Mockito.mock(SessionFactoryImplementor.class,
					AdditionalAnswers.delegatesTo(banco.factory()));
			Mockito.doReturn(servicosCom(Mockito.mock(EventListenerRegistry.class))).when(factory).getServiceRegistry();
			Mockito.when(factories.getInstance()).thenReturn(factory);
			ServletContext contexto = Mockito.mock(ServletContext.class);
			Mockito.when(contexto.getInitParameter("ARQUIVO_UPLOAD_FORPDI")).thenReturn(publica.getPath());
			Mockito.doAnswer(chamada -> {
				Thread.sleep(300);
				return null;
			}).when(contexto).removeAttribute(SecurityFilter.UPDATING);
			ApplicationSetup setup = new ApplicationSetup(factories, comDao(TenantAwareDAO.class));
			setup.stopAtShutdown(contexto); // antes de iniciar, não há o que esperar
			setup.initializeAtStartup(contexto);
			setup.stopAtShutdown(contexto);
			Assert.assertFalse(setup.mover.isAlive());
			Assert.assertTrue("O resto fica para a próxima inicialização", publica.list().length > 0);
		} finally {
			System.clearProperty("store.files");
		}
	}

	/** Sem o qualificador, o método também rodaria no desligamento. */
	@Test
	public void osArquivosAntigosSoSaoMovidosNaInicializacao() throws Exception {
		Initialized evento = ApplicationSetup.class.getMethod("initializeAtStartup", ServletContext.class)
				.getParameters()[0].getAnnotation(Initialized.class);
		Assert.assertEquals(ApplicationScoped.class, evento.value());
		BeforeDestroyed fim = ApplicationSetup.class.getMethod("stopAtShutdown", ServletContext.class)
				.getParameters()[0].getAnnotation(BeforeDestroyed.class);
		Assert.assertEquals("Antes que o SessionFactory feche", ApplicationScoped.class, fim.value());
	}

	private static ServiceRegistryImplementor servicosCom(EventListenerRegistry registro) {
		ServiceRegistryImplementor servicos = Mockito.mock(ServiceRegistryImplementor.class);
		Mockito.when(servicos.getService(EventListenerRegistry.class)).thenReturn(registro);
		return servicos;
	}

	private static Company instituicao() {
		Company company = new Company();
		company.setName("A");
		company.setLogo("logo.png");
		return company;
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
