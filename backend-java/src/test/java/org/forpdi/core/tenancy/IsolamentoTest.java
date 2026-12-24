package org.forpdi.core.tenancy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.Serializable;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.forpdi.core.company.Company;
import org.forpdi.core.jobs.InternalTaskKey;
import org.forpdi.core.jobs.InternalTaskKeyDeTeste;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.InternalTask;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forpdi.testes.Rotas;
import org.hibernate.metadata.ClassMetadata;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import br.com.caelum.vraptor.Get;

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
				.com("AttributeInstance.valueAsDate", new Date());
		for (Class<? extends Serializable> tipo : entidades()) {
			massa.um(tipo);
		}
	}

	private List<Class<? extends Serializable>> entidades() {
		Map<String, Class<? extends Serializable>> tipos = new TreeMap<>();
		for (ClassMetadata metadados : cenario.factory().getAllClassMetadata().values()) {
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
			} else if (cenario.factory().getClassMetadata(tipos[i]) != null) {
				args[i] = referencia(tipos[i], id);
			}
		}
		return args;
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
		List<String> semFiltro = new ArrayList<>();
		for (Method rota : Rotas.todas()) {
			if ("login".equals(rota.getName())) {
				continue;
			}
			if (rota.isAnnotationPresent(InternalTask.class)) {
				cenario.cabecalho(InternalTaskKey.HEADER, InternalTaskKeyDeTeste.valor());
			}
			for (Long id : new Long[] { ID_DE_A, null }) {
				cenario.como(chefe);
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
		assertEquals("", String.join("\n", semFiltro));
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
