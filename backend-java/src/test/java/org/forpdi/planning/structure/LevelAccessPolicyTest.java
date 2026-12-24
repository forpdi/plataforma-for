package org.forpdi.planning.structure;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.jobs.EmailSenderTask;
import org.forpdi.core.notification.Notification;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.DateField;
import org.forpdi.planning.attribute.types.NumberField;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.attribute.types.TextField;
import org.forpdi.planning.fields.FieldsController;
import org.forpdi.planning.fields.actionplan.ActionPlan;
import org.forpdi.planning.fields.budget.BudgetController;
import org.forpdi.planning.permissions.ManagePlanPermission;
import org.forpdi.planning.permissions.UpdateGoalPermission;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forpdi.testes.Rotas;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mockito;

import br.com.caelum.vraptor.Post;

public class LevelAccessPolicyTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private User responsavel;
	private User colega;
	private User auditor;
	private User gerente;
	private StructureLevelInstance meta;
	private Attribute alcancado;
	private Attribute descricao;
	private Attribute campoResponsavel;

	@Before
	public void preparar() {
		cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		responsavel = cenario.membro("responsavel@a.edu.br", a, AccessLevels.COLABORATOR);
		colega = cenario.membro("colega@a.edu.br", a, AccessLevels.COLABORATOR);
		auditor = cenario.membro("auditor@a.edu.br", a, AccessLevels.AUDITOR);
		gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);

		Massa massa = new Massa(cenario, a, gerente).com("StructureLevel.goal", true);
		StructureLevelInstance indicador = massa.novo(StructureLevelInstance.class);
		cenario.salvar(indicador);
		meta = massa.com("StructureLevelInstance.parent", indicador.getId()).um(StructureLevelInstance.class);
		campoResponsavel = atributo(massa, ResponsibleField.class.getCanonicalName(), false,
				responsavel.getId().toString());
		descricao = atributo(massa, TextField.class.getCanonicalName(), false, "original");
		alcancado = atributo(massa, NumberField.class.getCanonicalName(), true, "1");
	}

	private Attribute atributo(Massa massa, String tipo, boolean alcancado, String valor) {
		Attribute atributo = massa.novo(Attribute.class);
		atributo.setType(tipo);
		atributo.setReachedField(alcancado);
		cenario.salvar(atributo);
		AttributeInstance instancia = new AttributeInstance();
		instancia.setAttribute(atributo);
		instancia.setLevelInstance(meta);
		instancia.setValue(valor);
		cenario.salvar(instancia);
		return atributo;
	}

	private String valor(Attribute atributo) {
		cenario.novaRequisicao();
		for (Object objeto : cenario.dao().newCriteria(AttributeInstance.class).list()) {
			AttributeInstance instancia = (AttributeInstance) objeto;
			if (instancia.getAttribute().getId().equals(atributo.getId())) {
				return instancia.getValue();
			}
		}
		return null;
	}

	private Resposta editarMeta() {
		String json = "{\"levelInstance\":{\"id\":" + meta.getId() + ",\"name\":\"Outro nome\",\"level\":{\"attributes\":["
				+ campo(campoResponsavel, colega.getId().toString()) + "," + campo(descricao, "alterada") + ","
				+ campo(alcancado, "7") + "]}},\"url\":\"https://outro.br/\"}";
		return cenario.enviarJson(StructureController.class, "saveLevelAttributesInstance", json);
	}

	private static String campo(Attribute atributo, String valor) {
		return "{\"id\":" + atributo.getId() + ",\"attributeInstance\":{\"value\":\"" + valor + "\"}}";
	}

	private Resposta criarAcao() {
		ActionPlan acao = new ActionPlan();
		acao.setDescription("Ação");
		acao.setResponsible("Alguém");
		return cenario.executar(FieldsController.class, "saveAction", acao, meta.getId(), "2026-01-01", "2026-02-01");
	}

	@Test
	public void auditorNaoAlteraNada() {
		cenario.como(auditor);
		int conferidos = 0;
		for (Method rota : Rotas.todas()) {
			Class<?> controller = rota.getDeclaringClass();
			if ((controller == FieldsController.class || controller == BudgetController.class)
					&& rota.isAnnotationPresent(Post.class)) {
				assertEquals(rota.getName(), 401,
						cenario.executar(rota, new Object[rota.getParameterTypes().length]).status());
				conferidos++;
			}
		}
		assertTrue("Conferidos: " + conferidos, conferidos >= 20);
		assertEquals(401, editarMeta().status());
	}

	@Test
	public void colaboradorNaoAlteraMetaDeOutraPessoa() {
		cenario.como(colega);
		assertEquals(403, editarMeta().status());
		assertEquals(403, criarAcao().status());
		assertEquals(403, cenario.executar(StructureController.class, "updateLevelGoal", meta.getId(), "9").status());
		assertEquals(403,
				cenario.executar(StructureController.class, "closeLevelGoal", meta.getId(), true).status());
		assertEquals("1", valor(alcancado));
	}

	@Test
	public void responsavelSoInformaOResultadoEConcluiAMeta() {
		cenario.como(responsavel);
		Resposta resposta = editarMeta();
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals("7", valor(alcancado));
		assertEquals("original", valor(descricao));
		assertEquals(responsavel.getId().toString(), valor(campoResponsavel));
		assertFalse("Outro nome".equals(cenario.dao().exists(meta.getId(), StructureLevelInstance.class).getName()));

		assertTrue(criarAcao().sucesso());
		assertEquals("Só quem gerencia reabre a meta", 403,
				cenario.executar(StructureController.class, "closeLevelGoal", meta.getId(), false).status());
		assertTrue(cenario.executar(StructureController.class, "closeLevelGoal", meta.getId(), true).sucesso());
	}

	@Test
	public void gerenteEditaTodosOsCampos() {
		cenario.como(gerente);
		assertTrue(editarMeta().sucesso());
		assertEquals("alterada", valor(descricao));
		assertEquals(colega.getId().toString(), valor(campoResponsavel));
	}

	@Test
	public void avisosSoLevamAPaginasDoSistema() {
		cenario.como(gerente);
		assertTrue(editarMeta().sucesso());
		cenario.novaRequisicao();
		List<?> avisos = cenario.dao().newCriteria(Notification.class).list();
		assertFalse(avisos.isEmpty());
		StructureLevelInstance gravada = cenario.dao().exists(meta.getId(), StructureLevelInstance.class);
		for (Object aviso : avisos) {
			assertTrue(((Notification) aviso).getUrl(), ((Notification) aviso).getUrl().endsWith("a.edu.br/#/plan/"
					+ gravada.getPlan().getParent().getId() + "/details/subplan/level/" + meta.getId()));
		}
	}

	@Test
	public void permissoesConcedidasAmpliamOAcesso() {
		cenario.conceder(colega, a, UpdateGoalPermission.class);
		cenario.como(colega);
		assertTrue(cenario.executar(StructureController.class, "updateLevelGoal", meta.getId(), "9").sucesso());
		assertEquals(403, editarMeta().status());

		cenario.conceder(colega, a, ManagePlanPermission.class);
		assertTrue(editarMeta().sucesso());
	}

	@Test
	public void atributoDeOutroNivelEhRecusado() {
		StructureLevel outroNivel = new Massa(cenario, a, gerente).um(StructureLevel.class);
		Attribute outro = cenario.dao().exists(descricao.getId(), Attribute.class);
		outro.setLevel(outroNivel);
		cenario.dao().persist(outro);
		cenario.como(gerente);
		assertEquals(400, editarMeta().status());
		assertEquals("Nenhum atributo foi gravado", "1", valor(alcancado));
	}

	private Resposta comoColaborador() {
		cenario.como(colega);
		return editarMeta();
	}

	/** Pode ficar em branco depois de uma importação, se o campo não for obrigatório. */
	@Test
	public void metaSemResponsavelPodeSerEditada() {
		Attribute prazo = cenario.dao().exists(descricao.getId(), Attribute.class);
		prazo.setType(DateField.class.getCanonicalName());
		cenario.dao().persist(prazo);
		for (String data : new String[] { "01/02/2026", "02/02/2026" }) {
			cenario.como(gerente);
			String json = "{\"levelInstance\":{\"id\":" + meta.getId() + ",\"name\":\"Nome\",\"level\":{\"attributes\":[{\"id\":"
					+ campoResponsavel.getId() + ",\"attributeInstance\":{\"value\":null}}," + campo(prazo, data) + "]}}}";
			Resposta resposta = cenario.enviarJson(StructureController.class, "saveLevelAttributesInstance", json);
			assertTrue(resposta.toString(), resposta.sucesso());
			assertNull(valor(campoResponsavel));
			assertEquals("Fica sem linha, como um nível que nunca teve responsável", 0, cenario.dao()
					.newCriteria(AttributeInstance.class).add(Restrictions.eq("attribute", campoResponsavel)).list().size());
		}
		assertEquals(403, comoColaborador().status());
		cenario.como(gerente);
		assertTrue(cenario.executar(StructureController.class, "closeLevelGoal", meta.getId(), true).sucesso());
	}

	/** Uma versão anterior podia gravar o responsável em branco. */
	@Test
	public void responsavelGravadoEmBrancoNaoImpedeOAcesso() {
		for (String vazio : new String[] { "", null }) {
			cenario.novaRequisicao();
			AttributeInstance linha = (AttributeInstance) cenario.dao().newCriteria(AttributeInstance.class)
					.add(Restrictions.eq("attribute", campoResponsavel)).uniqueResult();
			linha.setValue(vazio);
			cenario.dao().persist(linha);
			assertEquals(403, comoColaborador().status());
		}
	}
}
