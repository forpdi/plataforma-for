package org.forpdi.core.tenancy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.Serializable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

import org.forpdi.core.company.Company;
import org.forpdi.core.jobs.InternalTaskKey;
import org.forpdi.core.jobs.InternalTaskKeyDeTeste;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.InternalTask;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forpdi.testes.Rotas;
import org.hibernate.Session;
import org.hibernate.metadata.ClassMetadata;
import org.hibernate.type.Type;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import br.com.caelum.vraptor.Get;
import br.com.caelum.vraptor.boilerplate.bean.PaginatedList;
import br.com.caelum.vraptor.http.Parameter;
import br.com.caelum.vraptor.http.ParanamerNameProvider;
import jakarta.persistence.Transient;

/**
 * Chama todos os endpoints como administrador da instituição A. Cada entidade tem
 * um registro por instituição, com id 1 em A e id 2 em B, então basta trocar o
 * número recebido para simular o acesso aos dados de outra instituição.
 */
public class IsolamentoTest {

	private static final String SEGREDO = "-segredo-de-B";
	private static final long ID_DE_A = 1L;
	private static final long ID_DE_B = 2L;

	@Rule
	public Cenario cenario = new Cenario();

	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

	private User chefe;

	@After
	public void limpar() {
		System.clearProperty("store.files");
		System.clearProperty("store.pdfs");
	}

	@Before
	public void preparar() {
		System.setProperty("store.files", pasta.getRoot().getPath());
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		cenario.parametroDeContexto("ARQUIVO_UPLOAD_FORPDI", pasta.getRoot().getPath());
		cenario.parametroDeContexto("ARQUIVO_DOWNLOAD_FORPDI", "/upload");
		Company a = cenario.instituicao("A");
		Company b = cenario.instituicao("B" + SEGREDO);
		cenario.em(cenario.dominio(a, "a.edu.br"));
		cenario.dominio(b, "b.edu.br");
		chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		User vitima = cenario.membro("vitima@b.edu.br", b, AccessLevels.COLABORATOR);
		vitima.setName("Vítima" + SEGREDO);
		cenario.dao().persist(vitima);
		povoar(new Massa(cenario, a, chefe));
		povoar(new Massa(cenario, b, vitima).marcar(SEGREDO));
	}

	private void povoar(Massa massa) {
		massa.com("StructureLevel.goal", true).com("StructureLevel.indicator", true).com("StructureLevel.objective", true)
				.com("AttributeInstance.valueAsDate", new Date()).com("Policy.description", "texto")
				.com("PlanRisk.description", "texto").com("BudgetElement.balanceAvailable", 1000.0);
		for (Class<? extends Serializable> tipo : entidades()) {
			massa.um(tipo);
		}
	}

	private List<Class<? extends Serializable>> entidades() {
		Map<String, Class<? extends Serializable>> tipos = new TreeMap<>();
		for (ClassMetadata metadados : cenario.entidades()) {
			Class<?> tipo = metadados.getMappedClass();
			if (TenantOwnership.isOwned(tipo) && !metadados.getIdentifierType().isComponentType()) {
				tipos.put(tipo.getName(), tipo.asSubclass(Serializable.class));
			}
		}
		return new ArrayList<>(tipos.values());
	}

	/** Estado de todos os registros de B, para conferir que nada mudou. */
	private Map<String, String> retratoDeB() {
		cenario.novaRequisicao();
		Map<String, String> retrato = new TreeMap<>();
		for (Class<? extends Serializable> tipo : entidades()) {
			ClassMetadata metadados = cenario.factory().getClassMetadata(tipo);
			Object registro = cenario.dao().exists(ID_DE_B, tipo);
			StringBuilder valores = new StringBuilder(registro == null ? "excluído" : "");
			for (int i = 0; registro != null && i < metadados.getPropertyNames().length; i++) {
				if (!metadados.getPropertyTypes()[i].isAssociationType()) {
					valores.append(metadados.getPropertyNames()[i]).append('=')
							.append(metadados.getPropertyValue(registro, metadados.getPropertyNames()[i])).append(';');
				}
			}
			retrato.put(tipo.getSimpleName(), valores.toString());
		}
		return retrato;
	}

	/** Quantos registros de cada tipo pertencem a B, para perceber os que forem criados nela. */
	private Map<String, Long> contagemDeB() {
		cenario.novaRequisicao();
		Map<String, Long> contagem = new TreeMap<>();
		for (Class<? extends Serializable> tipo : entidades()) {
			long total = 0;
			for (Object registro : cenario.dao().newCriteria(tipo).list()) {
				Long dona = TenantOwnership.companyOf(registro, (documento, id) -> TenantOwnership.companyOf(documento
						? cenario.dao().exists(id, DocumentAttribute.class) : cenario.dao().exists(id, Attribute.class), null));
				total += Long.valueOf(ID_DE_B).equals(dona) ? 1 : 0;
			}
			contagem.put(tipo.getSimpleName(), total);
		}
		return contagem;
	}

	private Object[] argumentos(Method metodo, long id) {
		Class<?>[] tipos = metodo.getParameterTypes();
		Object[] args = new Object[tipos.length];
		for (int i = 0; i < tipos.length; i++) {
			if (tipos[i] == Long.class || tipos[i] == long.class) {
				args[i] = id;
			} else if (tipos[i] == Integer.class || tipos[i] == int.class) {
				args[i] = 1;
			} else if (tipos[i] == boolean.class || tipos[i] == Boolean.class) {
				args[i] = false;
			} else if (tipos[i] == String.class) {
				args[i] = String.valueOf(id);
			} else if (tipos[i] == double.class) {
				args[i] = 0.0;
			} else if (tipos[i] == Long[].class) {
				args[i] = new Long[] { id };
			} else if (cenario.entidade(tipos[i])) {
				args[i] = referencia(tipos[i], id);
			}
		}
		return args;
	}

	// ---------------------------------------------------------------- um registro alheio por vez

	/** Copia o registro de A, com as associações só com o id, como chegam do JSON. */
	private Object comoNoJson(Class<?> tipo, int alheio, int[] posicao) {
		return comoNoJson(tipo, alheio, posicao, 0);
	}

	private Object comoNoJson(Class<?> tipo, int alheio, int[] posicao, int profundidade) {
		try {
			Object copia = tipo.getDeclaredConstructor().newInstance();
			ClassMetadata metadados = cenario.factory().getClassMetadata(tipo);
			Object gravado = metadados.getIdentifierType().isComponentType() ? null
					: cenario.dao().exists(ID_DE_A, tipo.asSubclass(Serializable.class));
			if (!metadados.getIdentifierType().isComponentType()) {
				Cenario.definir(copia, "id", idDaVez(alheio, posicao));
			}
			String[] nomes = metadados.getPropertyNames();
			for (int i = 0; gravado != null && i < nomes.length; i++) {
				Type tipoDoCampo = metadados.getPropertyTypes()[i];
				Object valor = metadados.getPropertyValue(gravado, nomes[i]);
				if (tipoDoCampo.isEntityType() && valor != null) {
					Cenario.definir(copia, nomes[i], referencia(tipoDoCampo.getReturnedClass(), idDaVez(alheio, posicao)));
				} else if (!tipoDoCampo.isAssociationType()) {
					Cenario.definir(copia, nomes[i],
							"parent".equals(nomes[i]) && valor instanceof Long ? idDaVez(alheio, posicao) : valor);
				}
			}
			for (Field campo : tipo.getDeclaredFields()) {
				if (profundidade < 2 && !Modifier.isStatic(campo.getModifiers())) {
					preencherAuxiliar(copia, campo, alheio, posicao, profundidade);
				}
			}
			return copia;
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError(ex);
		}
	}

	/** Listas e campos que não são gravados junto com o registro, mas que as rotas leem do JSON. */
	private void preencherAuxiliar(Object copia, Field campo, int alheio, int[] posicao, int profundidade) {
		if (campo.getGenericType() instanceof ParameterizedType) {
			java.lang.reflect.Type item = ((ParameterizedType) campo.getGenericType()).getActualTypeArguments()[0];
			if (item instanceof Class && cenario.entidade((Class<?>) item)) {
				List<Serializable> lista = new ArrayList<>(Collections.singletonList(
						(Serializable) comoNoJson((Class<?>) item, alheio, posicao, profundidade + 1)));
				Cenario.definir(copia, campo.getName(),
						campo.getType() == PaginatedList.class ? new PaginatedList<Serializable>(lista, 1L) : lista);
			}
		} else if (campo.isAnnotationPresent(Transient.class) && cenario.entidade(campo.getType())
				&& campo.getType() != copia.getClass()) {
			Cenario.definir(copia, campo.getName(), comoNoJson(campo.getType(), alheio, posicao, profundidade + 1));
		}
	}

	private long idDaVez(int alheio, int[] posicao) {
		return posicao[0]++ == alheio ? ID_DE_B : ID_DE_A;
	}

	private Object valor(java.lang.reflect.Type tipo, String nome, int alheio, int[] posicao) {
		if (tipo instanceof ParameterizedType) {
			Class<?> colecao = (Class<?>) ((ParameterizedType) tipo).getRawType();
			Object item = valor(((ParameterizedType) tipo).getActualTypeArguments()[0], nome, alheio, posicao);
			List<Serializable> lista = new ArrayList<>(Collections.singletonList((Serializable) item));
			return colecao == PaginatedList.class ? new PaginatedList<Serializable>(lista, 1L) : lista;
		}
		Class<?> classe = (Class<?>) tipo;
		if (classe == Long.class || classe == long.class) {
			return idDaVez(alheio, posicao);
		}
		if (classe == Long[].class) {
			return new Long[] { idDaVez(alheio, posicao) };
		}
		if (classe == Double.class) {
			return nome.toLowerCase(Locale.ROOT).contains("list") ? (Object) Double.valueOf(idDaVez(alheio, posicao)) : (Object) 1.0;
		}
		if (classe == double.class) {
			return 1.0;
		}
		if (classe == Integer.class || classe == int.class) {
			return 1;
		}
		if (classe == Boolean.class || classe == boolean.class) {
			return true;
		}
		if (classe == String.class) {
			return texto(nome.toLowerCase(Locale.ROOT), alheio, posicao);
		}
		if (classe == String[].class) {
			return new String[] { "texto" };
		}
		if (classe == Integer[].class) {
			return new Integer[] { 10 };
		}
		return cenario.entidade(classe) ? comoNoJson(classe, alheio, posicao) : null;
	}

	private String texto(String nome, int alheio, int[] posicao) {
		if (nome.matches("begin|end|.*date.*|dt.*")) {
			return "01/01/2026";
		}
		if (nome.matches(".*(id|ids|lista|macro|plan|plans|sections?|units?|itens|subitens)")) {
			return String.valueOf(idDaVez(alheio, posicao));
		}
		return nome.contains("mail") ? "nova@a.edu.br" : "10";
	}

	private Object[] argumentos(Method rota, int alheio, int[] posicao) {
		Parameter[] parametros = new ParanamerNameProvider().parametersFor(rota);
		Object[] args = new Object[parametros.length];
		for (int i = 0; i < args.length; i++) {
			args[i] = valor(rota.getGenericParameterTypes()[i], parametros[i].getName(), alheio, posicao);
		}
		return args;
	}

	private void sql(String comando) {
		cenario.novaRequisicao();
		try (Session session = cenario.factory().openSession()) {
			session.doWork(connection -> {
				try (Statement statement = connection.createStatement()) {
					statement.execute(comando);
				}
			});
		}
	}

	@Test
	public void umUnicoRegistroAlheioNoMeioDosPropriosNaoPassa() throws Exception {
		File copia = new File(pasta.getRoot(), "banco.sql");
		sql("SCRIPT DROP TO '" + copia.getPath() + "'");
		Map<String, String> antes = retratoDeB();
		Map<String, Long> quantidade = contagemDeB();
		int comSucesso = 0;
		List<String> vazamentos = new ArrayList<>();
		for (Method rota : Rotas.todas()) {
			if (rota.isAnnotationPresent(InternalTask.class) || rota.getName().matches("login|logoutAjax")) {
				continue;
			}
			String nome = rota.getDeclaringClass().getSimpleName() + "." + rota.getName();
			int alternativas = 0;
			for (int alheio = -1; alheio < alternativas; alheio++) {
				cenario.novaRequisicao();
				int[] posicao = { 0 };
				Object[] args = argumentos(rota, alheio, posicao);
				alternativas = posicao[0];
				Resposta resposta;
				try {
					resposta = cenario.como(chefe).executar(rota, args);
				} catch (AssertionError erro) {
					vazamentos.add(nome + " lançou " + erro.getCause());
					continue;
				}
				comSucesso += alheio < 0 && resposta.status() == 200 ? 1 : 0;
				if (resposta.corpo().contains(SEGREDO)) {
					vazamentos.add(nome + " devolveu dados de B na alternativa " + alheio);
				}
				Map<String, String> depois = retratoDeB();
				for (String tipo : antes.keySet()) {
					if (!antes.get(tipo).equals(depois.get(tipo))) {
						vazamentos.add(nome + " alterou " + tipo + " de B na alternativa " + alheio);
					}
				}
				if (!rota.isAnnotationPresent(Get.class) || !antes.equals(depois)) {
					if (!quantidade.equals(contagemDeB())) {
						vazamentos.add(nome + " criou ou tirou registros de B na alternativa " + alheio);
					}
					sql("RUNSCRIPT FROM '" + copia.getPath() + "'");
				}
			}
		}
		assertEquals(new ArrayList<String>(), vazamentos);
		// Sem isto, um erro nos argumentos faria as rotas pararem antes de chegar ao banco.
		assertTrue("Rotas que funcionam com os próprios registros: " + comSucesso, comSucesso >= 170);
	}

	private Object referencia(Class<?> tipo, long id) {
		try {
			Object objeto = tipo.newInstance();
			ClassMetadata metadados = cenario.factory().getClassMetadata(tipo);
			if (!metadados.getIdentifierType().isComponentType()) {
				Cenario.definir(objeto, "id", id);
			}
			return objeto;
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError(ex);
		}
	}

	@Test
	public void nenhumEndpointAlcancaDadosDeOutraInstituicao() throws Exception {
		Map<String, String> antes = retratoDeB();
		List<String> vazamentos = new ArrayList<>();
		int chamadas = 0;
		for (Method rota : Rotas.todas()) {
			if (rota.isAnnotationPresent(InternalTask.class) || "login".equals(rota.getName())) {
				continue;
			}
			cenario.como(chefe);
			String nome = rota.getDeclaringClass().getSimpleName() + "." + rota.getName();
			Resposta resposta;
			try {
				resposta = cenario.executar(rota, argumentos(rota, ID_DE_B));
			} catch (AssertionError erro) {
				vazamentos.add(nome + " lançou " + erro.getCause());
				continue;
			}
			chamadas++;
			if (resposta.corpo().contains(SEGREDO)) {
				vazamentos.add(nome + " devolveu dados de B");
			}
			Map<String, String> depois = retratoDeB();
			if (!antes.equals(depois)) {
				for (String tipo : antes.keySet()) {
					if (!antes.get(tipo).equals(depois.get(tipo))) {
						vazamentos.add(nome + " alterou " + tipo + " de B");
					}
				}
				antes = depois;
			}
		}
		assertTrue("Chamou " + chamadas, chamadas > 200);
		assertEquals(new ArrayList<String>(), vazamentos);
	}

	@Test
	public void dadosPessoaisNaoAparecemParaColegas() throws Exception {
		Company a = cenario.dao().exists(ID_DE_A, Company.class);
		chefe = cenario.dao().exists(chefe.getId(), User.class);
		chefe.setCpf("cpf-sigiloso");
		chefe.setCellphone("celular-sigiloso");
		chefe.setPhone("telefone-sigiloso");
		chefe.setEmail("email-sigiloso@a.edu.br");
		cenario.dao().persist(chefe);
		User colega = cenario.membro("colega@a.edu.br", a, AccessLevels.COLABORATOR);
		List<String> vazamentos = new ArrayList<>();
		int comNome = 0;
		for (Method rota : Rotas.todas()) {
			if (!rota.isAnnotationPresent(Get.class) || "logout".equals(rota.getName())) {
				continue;
			}
			String corpo = cenario.como(colega).executar(rota, argumentos(rota, ID_DE_A)).corpo();
			comNome += corpo.contains(chefe.getName()) ? 1 : 0;
			if (corpo.contains("-sigiloso")) {
				vazamentos.add(rota.getDeclaringClass().getSimpleName() + "." + rota.getName());
			}
		}
		assertTrue("Respostas que citam a pessoa: " + comNome, comNome > 5);
		assertEquals(new ArrayList<String>(), vazamentos);
	}

	/** Uma consulta sem filtro não vaza mais dados, mas derruba a tela de quem tem direito a ela. */
	@Test
	public void consultasDaPropriaInstituicaoTemFiltro() throws Exception {
		assertEquals("", String.join("\n", this.consultasSemFiltro(chefe)));
	}

	/** Uma consulta só pela pessoa também traz o que ela tem na outra instituição. */
	@Test
	public void consultasDeQuemParticipaDeDuasInstituicoesTemFiltro() throws Exception {
		TreeSet<String> semFiltro = new TreeSet<>();
		for (AccessLevels nivel : new AccessLevels[] { AccessLevels.COLABORATOR, AccessLevels.MANAGER, AccessLevels.COMPANY_ADMIN }) {
			cenario.novaRequisicao();
			Company b = cenario.dao().exists(ID_DE_B, Company.class);
			User pessoa = cenario.membro(nivel + "@edu.br", cenario.dao().exists(ID_DE_A, Company.class), nivel);
			cenario.vincular(pessoa, b, nivel);
			for (long id : new long[] { ID_DE_A, ID_DE_B }) {
				this.povoar(new Massa(cenario, cenario.dao().exists(id, Company.class), pessoa).com("CompanyUser.accessLevel", nivel.getLevel())
						.com("Attribute.type", ResponsibleField.class.getCanonicalName()).com("AttributeInstance.value", pessoa.getId().toString()));
			}
			for (String consulta : this.consultasSemFiltro(pessoa)) {
				semFiltro.add(nivel + " " + consulta);
			}
		}
		assertEquals("", String.join("\n", semFiltro));
	}

	private List<String> consultasSemFiltro(User pessoa) {
		List<String> semFiltro = new ArrayList<>();
		for (Method rota : Rotas.todas()) {
			if ("login".equals(rota.getName())) {
				continue;
			}
			if (rota.isAnnotationPresent(InternalTask.class)) {
				cenario.cabecalho(InternalTaskKey.HEADER, InternalTaskKeyDeTeste.valor());
			}
			for (Long id : new Long[] { ID_DE_A, null }) {
				cenario.como(pessoa);
				cenario.violacoes().clear();
				try {
					cenario.executar(rota, id == null ? semFiltros(rota) : argumentos(rota, id));
				} catch (AssertionError erro) {
					// Argumento obrigatório ausente: não interessa a este teste.
				}
				for (TenantViolationException violacao : cenario.violacoes()) {
					semFiltro.add(rota.getDeclaringClass().getSimpleName() + "." + rota.getName() + "(" + id + "): "
							+ violacao.getMessage() + " em " + origem(violacao));
				}
			}
		}
		return semFiltro;
	}

	private Object[] semFiltros(Method rota) {
		Object[] args = argumentos(rota, ID_DE_A);
		for (int i = 0; i < args.length; i++) {
			if (!rota.getParameterTypes()[i].isPrimitive() && !(args[i] instanceof Integer)) {
				args[i] = null;
			}
		}
		return args;
	}

	private static String origem(Throwable erro) {
		for (StackTraceElement chamada : erro.getStackTrace()) {
			if (chamada.getClassName().startsWith("org.forpdi.") && !chamada.getClassName().contains(".tenancy.")
					&& !chamada.getClassName().contains(".testes.") || chamada.getClassName().startsWith("org.forrisco.")) {
				return chamada.getClassName().replaceAll(".*[.]", "") + "." + chamada.getMethodName() + ":"
						+ chamada.getLineNumber();
			}
		}
		return "?";
	}
}
