package org.forpdi.planning.fields;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.Serializable;
import java.util.Arrays;
import java.util.function.Function;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.types.ScheduleField;
import org.forpdi.planning.attribute.types.SelectField;
import org.forpdi.planning.attribute.types.TextField;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.planning.document.DocumentController;
import org.forpdi.planning.document.DocumentSection;
import org.forpdi.planning.fields.schedule.Schedule;
import org.forpdi.planning.fields.schedule.ScheduleStructure;
import org.forpdi.planning.fields.table.TableFields;
import org.forpdi.planning.fields.table.TableStructure;
import org.forpdi.planning.structure.StructureController;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.hibernate.Session;
import org.hibernate.criterion.Projections;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/** Um campo de tipo desconhecido impede abrir a página em que ele está. */
public class TiposDeCampoTest {

	private static final String TEXTO = TextField.class.getCanonicalName();

	@Rule
	public Cenario cenario = new Cenario();

	private Massa massa;
	private User gerente;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		cenario.em(cenario.dominio(a, "a.edu.br"));
		gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		massa = new Massa(cenario, a, gerente);
		cenario.como(gerente);
	}

	private int gravados(Class<? extends Serializable> tipo) {
		cenario.novaRequisicao();
		return cenario.dao().newCriteria(tipo).list().size();
	}

	private void assertSoAceitaTiposConhecidos(Class<? extends Serializable> gravado, Function<String, Integer> criar) {
		for (String tipo : new String[] { "org.forpdi.Inexistente", "", null }) {
			assertEquals(tipo, Integer.valueOf(400), criar.apply(tipo));
			assertEquals("Nada é gravado", 0, gravados(gravado));
		}
		assertEquals(Integer.valueOf(200), criar.apply(TEXTO));
		assertTrue(gravados(gravado) > 0);
	}

	@Test
	public void campoDoDocumento() {
		Long secao = massa.um(DocumentSection.class).getId();
		assertSoAceitaTiposConhecidos(DocumentAttribute.class, tipo -> cenario
				.executar(DocumentController.class, "createAttribute", secao, "Campo", tipo, false).status());
	}

	@Test
	public void campoDeCronogramaNoDocumentoEhCriadoPorInteiro() {
		Long secao = massa.um(DocumentSection.class).getId();
		cenario.como(gerente);
		Resposta resposta = cenario.executar(DocumentController.class, "createAttribute", secao, "Campo",
				ScheduleField.class.getCanonicalName(), null);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(1, gravados(Schedule.class));
		try (Session session = cenario.factory().openSession()) {
			session.beginTransaction();
			session.createNativeQuery("alter table " + Schedule.TABLE + " add constraint falha check (id < 0) nocheck").executeUpdate();
			session.getTransaction().commit();
		}
		cenario.como(gerente);
		assertEquals(400, cenario.executar(DocumentController.class, "createAttribute", secao, "Outro",
				ScheduleField.class.getCanonicalName(), false).status());
		assertEquals("O campo não fica sem o cronograma", 1, gravados(DocumentAttribute.class));
	}

	@Test
	public void colunasDeTabela() {
		TableFields tabela = massa.um(TableFields.class);
		assertSoAceitaTiposConhecidos(TableStructure.class, tipo -> {
			tabela.setTableStructures(Arrays.asList(coluna(TEXTO), coluna(tipo)));
			return cenario.executar(FieldsController.class, "saveTableColumns", tabela).status();
		});
	}

	private static TableStructure coluna(String tipo) {
		TableStructure coluna = new TableStructure();
		coluna.setLabel("Coluna");
		coluna.setType(tipo);
		return coluna;
	}

	@Test
	public void colunasDeCronograma() {
		Schedule cronograma = massa.um(Schedule.class);
		assertSoAceitaTiposConhecidos(ScheduleStructure.class, tipo -> {
			ScheduleStructure valida = new ScheduleStructure();
			valida.setLabel("Coluna");
			valida.setType(TEXTO);
			ScheduleStructure outra = new ScheduleStructure();
			outra.setLabel("Coluna");
			outra.setType(tipo);
			cronograma.setScheduleStructures(Arrays.asList(valida, outra));
			return cenario.executar(FieldsController.class, "saveScheduleStructures", cronograma).status();
		});
	}

	/** As colunas de um campo do documento, como a tela envia: sem dizer que a tabela é de um documento. */
	@Test
	public void colunasDeUmCampoDoDocumentoComOutraInstituicaoNoSistema() {
		Massa deB = outraInstituicao();
		DocumentAttribute campo = massa.um(DocumentAttribute.class);
		assertEquals("Os ids dos campos de documento e de nível coincidem", campo.getId(), deB.um(Attribute.class).getId());
		TableFields tabela = massa.novo(TableFields.class);
		tabela.setAttributeId(campo.getId());
		tabela.setIsDocument(true);
		cenario.salvar(tabela);
		Schedule cronograma = massa.novo(Schedule.class);
		cronograma.setAttributeId(campo.getId());
		cronograma.setIsDocument(true);
		cenario.salvar(cronograma);
		cenario.como(gerente);

		String colunas = "[{\"label\":\"Coluna\",\"type\":\"" + TEXTO + "\"}]";
		Resposta resposta = cenario.enviarJson(FieldsController.class, "saveTableColumns", "{\"tableFields\":{\"id\":" + tabela.getId()
				+ ",\"tableStructures\":" + colunas + ",\"attributeId\":" + campo.getId() + "}}");
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(1, gravados(TableStructure.class));
		cenario.como(gerente);
		resposta = cenario.enviarJson(FieldsController.class, "saveScheduleStructures", "{\"schedule\":{\"id\":" + cronograma.getId()
				+ ",\"scheduleStructures\":" + colunas + ",\"attributeId\":" + campo.getId() + "}}");
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(1, gravados(ScheduleStructure.class));
	}

	@Test
	public void colunasSaoGravadasTodasOuNenhuma() {
		TableStructure longa = coluna(TEXTO);
		longa.setLabel(null); // o banco recusa
		TableFields tabela = massa.um(TableFields.class);
		tabela.setTableStructures(Arrays.asList(coluna(TEXTO), longa));
		cenario.como(gerente);
		assertEquals(400, cenario.executar(FieldsController.class, "saveTableColumns", tabela).status());
		assertEquals(0, gravados(TableStructure.class));
	}

	@Test
	public void colunasSoSaoGravadasNaPropriaInstituicao() {
		Massa deB = outraInstituicao();
		TableFields tabela = deB.um(TableFields.class);
		tabela.setTableStructures(Arrays.asList(coluna(TEXTO)));
		cenario.como(gerente);
		assertEquals(400, cenario.executar(FieldsController.class, "saveTableColumns", tabela).status());
		assertEquals(0, gravados(TableStructure.class));
	}

	private Massa outraInstituicao() {
		Company b = cenario.instituicao("B");
		return new Massa(cenario, b, cenario.membro("gerente@b.edu.br", b, AccessLevels.MANAGER));
	}

	@Test
	public void cronogramaDeUmNivelEhCarregado() {
		massa.com("Attribute.type", ScheduleField.class.getCanonicalName());
		Schedule cronograma = massa.novo(Schedule.class);
		cronograma.setAttributeId(massa.um(Attribute.class).getId());
		cronograma.setIsDocument(false);
		cenario.salvar(cronograma);
		Resposta resposta = cenario.executar(StructureController.class, "retrieveLevelAttributes",
				massa.um(StructureLevelInstance.class).getId());
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(cronograma.getId().longValue(), resposta.dados().getAsJsonObject().getAsJsonObject("level")
				.getAsJsonArray("attributes").get(0).getAsJsonObject().getAsJsonObject("schedule").get("id").getAsLong());
	}

	/** Os ids dos campos de documento e de nível são independentes, e podem coincidir. */
	@Test
	public void opcoesDeUmCampoDeDocumentoNaoAparecemNoNivel() {
		massa.com("Attribute.type", SelectField.class.getCanonicalName());
		Long campo = massa.um(Attribute.class).getId();
		Long nivel = massa.um(StructureLevelInstance.class).getId();
		Massa deB = outraInstituicao();
		deB.um(DocumentAttribute.class);
		for (Massa dono : new Massa[] { massa, deB }) {
			OptionsField opcao = dono.novo(OptionsField.class);
			opcao.setAttributeId(campo);
			opcao.setDocument(dono != massa);
			opcao.setLabel(dono == massa ? "Do nível" : "Do documento");
			cenario.salvar(opcao);
		}
		assertEquals("Os ids coincidem", campo, cenario.dao().newCriteria(DocumentAttribute.class)
				.setProjection(Projections.max("id")).uniqueResult());
		cenario.como(gerente);
		Resposta resposta = cenario.executar(StructureController.class, "retrieveLevelAttributes", nivel);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertTrue(resposta.toString(), resposta.corpo().contains("Do nível"));
		assertFalse(resposta.toString(), resposta.corpo().contains("Do documento"));
	}
}
