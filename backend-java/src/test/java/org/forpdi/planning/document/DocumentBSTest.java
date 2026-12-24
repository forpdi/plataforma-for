package org.forpdi.planning.document;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import org.forpdi.planning.attribute.AggregateIndicator;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.DateField;
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.parser.PdfTextExtractor;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.attribute.types.SelectPlan;
import org.forpdi.planning.attribute.types.TableField;
import org.forpdi.planning.fields.table.TableStructure;
import org.forpdi.planning.fields.table.TableValues;
import org.forpdi.planning.attribute.types.TextArea;
import org.forpdi.planning.plan.PlanController;
import org.forpdi.planning.attribute.types.StrategicObjective;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Resposta;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.hibernate.criterion.Order;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mockito;

public class DocumentBSTest {

	@Rule
	public Cenario cenario = new Cenario();

	/** As seções pré-textuais têm outro leiaute no PDF. */
	@Test
	public void copiaDoDocumentoMantemAsSecoesPreTextuais() {
		Company a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		Massa massa = new Massa(cenario, a, gerente).com("DocumentSection.preTextSection", true);
		massa.um(DocumentSection.class);
		PlanMacro copia = cenario.salvar(massa.novo(PlanMacro.class));
		cenario.em(cenario.dominio(a, "a.edu.br")).como(gerente);
		assertTrue(cenario.executarBS(DocumentBS.class).duplicateDocument(massa.um(PlanMacro.class), copia, true, Collections.emptyMap()));
		cenario.novaRequisicao();
		List<DocumentSection> secoes = cenario.dao().findByCriteria(
				cenario.dao().newCriteria(DocumentSection.class).addOrder(Order.asc("id")), DocumentSection.class);
		assertEquals(2, secoes.size());
		assertTrue(secoes.get(1).isPreTextSection());
	}

	/** O id do PDI de uma instituição costuma ser igual ao de um plano de metas de outra. */
	@Test
	public void objetivosVemDosPlanosDoProprioPdi() {
		Company a = cenario.instituicao("A");
		Massa outra = new Massa(cenario, a, cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER));
		outra.um(StructureLevelInstance.class);
		cenario.salvar(outra.novo(Plan.class));
		Company b = cenario.instituicao("B");
		User gerente = cenario.membro("gerente@b.edu.br", b, AccessLevels.MANAGER);
		Massa massa = new Massa(cenario, b, gerente).com("StructureLevel.objective", true)
				.com("StructureLevelInstance.name", "Objetivo da B")
				.com("DocumentAttribute.type", StrategicObjective.class.getCanonicalName());
		Long pdi = massa.um(PlanMacro.class).getId();
		assertNotNull("Existe um plano da A com o mesmo id", cenario.dao().exists(pdi, Plan.class));
		massa.um(StructureLevelInstance.class);
		massa.um(DocumentAttribute.class);
		cenario.em(cenario.dominio(b, "b.edu.br")).como(gerente);

		Resposta secao = cenario.executar(DocumentController.class, "getSectionAttributes", massa.um(DocumentSection.class).getId());
		assertTrue(secao.toString(), secao.sucesso());
		assertTrue(secao.toString(), secao.corpo().contains("Objetivo da B"));
		Resposta preenchidas = cenario.executar(DocumentController.class, "retrieveFilledSectionsByPlan", pdi);
		assertTrue(preenchidas.toString(), preenchidas.sucesso());
		cenario.executar(DocumentController.class, "exportDocument", "autor", "título", massa.um(DocumentSection.class).getId().toString());
		assertTrue(new String(cenario.arquivoDaResposta(), StandardCharsets.ISO_8859_1).startsWith("%PDF"));
	}

	private DocumentAttribute ultimoCampo() {
		cenario.novaRequisicao();
		return cenario.dao().findByCriteria(cenario.dao().newCriteria(DocumentAttribute.class).addOrder(Order.desc("id")).setMaxResults(1),
				DocumentAttribute.class).get(0);
	}

	@Test
	public void documentoDaCopiaUsaOsPlanosDaCopia() {
		Company a = cenario.instituicao("A");
		User administrador = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, administrador).com("DocumentAttribute.type", SelectPlan.class.getCanonicalName());
		Long original = massa.um(Plan.class).getId();
		massa.com("DocumentAttribute.value", original.toString()).com("DocumentAttribute.valueAsNumber", original.doubleValue());
		massa.um(DocumentAttribute.class);
		cenario.em(cenario.dominio(a, "a.edu.br"));
		for (boolean comPlanos : new boolean[] { true, false }) {
			PlanMacro copia = massa.novo(PlanMacro.class);
			copia.setId(massa.um(PlanMacro.class).getId());
			cenario.como(administrador);
			Resposta resposta = cenario.executar(PlanController.class, "duplicate", copia, comPlanos, comPlanos, true, true);
			assertTrue(resposta.toString(), resposta.sucesso());
			DocumentAttribute campo = ultimoCampo();
			assertEquals(resposta.dados().getAsJsonObject().get("id").getAsLong(),
					campo.getSection().getDocument().getPlan().getId().longValue());
			if (!comPlanos) {
				assertNull("A cópia não tem planos de metas", campo.getValue());
				assertNull(campo.getValueAsNumber());
				continue;
			}
			Plan copiado = cenario.dao().exists(Long.valueOf(campo.getValue()), Plan.class);
			assertEquals(copia.getId(), copiado.getParent().getId());
			assertEquals(copiado.getId().doubleValue(), campo.getValueAsNumber(), 0);
		}
	}

	/** Uma coluna excluída pode ter deixado valores, e um campo pode não ter chegado a ganhar a tabela. */
	@Test
	public void copiaDaTabelaIgnoraOQueNaoAparece() {
		Company a = cenario.instituicao("A");
		User administrador = cenario.membro("admin@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, administrador).com("DocumentAttribute.type", TableField.class.getCanonicalName())
				.com("TableFields.isDocument", true).com("TableValues.value", "de coluna excluída").com("TableStructure.deleted", true);
		massa.com("TableFields.attributeId", massa.um(DocumentAttribute.class).getId());
		massa.um(TableValues.class);
		TableStructure coluna = massa.novo(TableStructure.class);
		coluna.setDeleted(false);
		TableValues valor = massa.novo(TableValues.class);
		valor.setTableStructure(cenario.salvar(coluna));
		valor.setValue("aparece");
		cenario.salvar(valor);
		cenario.salvar(massa.novo(DocumentAttribute.class)); // sem tabela
		PlanMacro copia = cenario.salvar(massa.novo(PlanMacro.class));
		cenario.em(cenario.dominio(a, "a.edu.br")).como(administrador);
		assertTrue(cenario.executarBS(DocumentBS.class).duplicateDocument(massa.um(PlanMacro.class), copia, true, Collections.emptyMap()));
		cenario.novaRequisicao();
		List<TableValues> valores = cenario.dao().findByCriteria(cenario.dao().newCriteria(TableValues.class).addOrder(Order.asc("id")), TableValues.class);
		assertEquals(3, valores.size());
		assertEquals("aparece", valores.get(2).getValue());

		DocumentBS comFalha = Mockito.spy(cenario.executarBS(DocumentBS.class));
		Mockito.doReturn(false).when(comFalha).duplicateDocumentSectionAttribute(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
		PlanMacro outraCopia = cenario.salvar(massa.novo(PlanMacro.class));
		assertFalse("A cópia incompleta é recusada",
				comFalha.duplicateDocument(massa.um(PlanMacro.class), outraCopia, true, Collections.emptyMap()));
		assertTrue(cenario.executarBS(DocumentBS.class).duplicateDocument(massa.um(PlanMacro.class),
				cenario.salvar(massa.novo(PlanMacro.class)), true, Collections.emptyMap()));
	}

	/** A cópia de um PDI sem os planos de metas deixa em branco o campo que os escolhe. */
	@Test
	public void secaoAceitaPlanoDeMetasEmBrancoEGravaTudoOuNada() {
		Company a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		Massa massa = new Massa(cenario, a, gerente).com("DocumentAttribute.type", TextArea.class.getCanonicalName())
				.com("DocumentAttribute.value", "antes");
		DocumentAttribute texto = massa.um(DocumentAttribute.class);
		DocumentAttribute plano = massa.novo(DocumentAttribute.class);
		plano.setType(SelectPlan.class.getCanonicalName());
		plano.setValue("7");
		plano.setValueAsNumber(7.0);
		cenario.salvar(plano);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(gerente);
		for (String vazio : new String[] { null, "" }) {
			Resposta resposta = this.salvarSecao(texto, "depois" + vazio, plano, vazio);
			assertTrue(resposta.toString(), resposta.sucesso());
			assertNull(this.gravado(plano).getValueAsNumber());
			assertEquals("depois" + vazio, this.gravado(texto).getValue());
		}
		assertFalse(this.salvarSecao(texto, "não pode ficar", plano, "sem número").sucesso());
		assertEquals("depois", this.gravado(texto).getValue());
	}

	private DocumentAttribute gravado(DocumentAttribute campo) {
		cenario.novaRequisicao();
		return cenario.dao().exists(campo.getId(), DocumentAttribute.class);
	}

	private Resposta salvarSecao(DocumentAttribute texto, String valor, DocumentAttribute plano, String escolhido) {
		DocumentSection secao = new DocumentSection();
		secao.setId(texto.getSection().getId());
		secao.setName("Seção");
		List<DocumentAttribute> campos = new java.util.ArrayList<>();
		for (DocumentAttribute campo : new DocumentAttribute[] { texto, plano }) {
			DocumentAttribute enviado = new DocumentAttribute();
			enviado.setId(campo.getId());
			enviado.setValue(campo == texto ? valor : escolhido);
			campos.add(enviado);
		}
		secao.setDocumentAttributes(campos);
		return cenario.executar(DocumentController.class, "saveSectionAttributes", secao);
	}

	/** Um documento importado por uma versão anterior podia citar o plano de metas de outra instituição. */
	@Test
	public void pdfIgnoraOPlanoDeOutroPdi() {
		Company a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		Company b = cenario.instituicao("B");
		Plan alheio = new Massa(cenario, b, cenario.membro("bia@b.edu.br", b, AccessLevels.MANAGER)).um(Plan.class);
		Massa massa = new Massa(cenario, a, gerente).com("DocumentAttribute.type", TextArea.class.getCanonicalName())
				.com("DocumentAttribute.value", "Texto da seção");
		massa.um(DocumentAttribute.class);
		for (String valor : new String[] { alheio.getId().toString(), "" }) {
			DocumentAttribute campo = massa.novo(DocumentAttribute.class);
			campo.setType(SelectPlan.class.getCanonicalName());
			campo.setValue(valor);
			cenario.salvar(campo);
		}
		cenario.em(cenario.dominio(a, "a.edu.br")).como(gerente);
		Resposta resposta = cenario.executar(DocumentController.class, "exportDocument", "autor", "título",
				massa.um(DocumentSection.class).getId().toString());
		assertTrue(resposta.toString(), new String(cenario.arquivoDaResposta(), StandardCharsets.ISO_8859_1).startsWith("%PDF"));
	}

	/** Cada linha das tabelas do PDF mostrava o responsável e as datas da primeira. Os componentes podem não ter responsável. */
	@Test
	public void cadaLinhaDoPdfMostraOsDadosDoProprioNivel() throws Exception {
		Company a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		Massa massa = new Massa(cenario, a, gerente).com("StructureLevelInstance.aggregate", true)
				.com("Attribute.required", true).com("StructureLevel.indicator", true);
		Attribute responsavel = campo(massa, ResponsibleField.class, false);
		Attribute inicio = campo(massa, DateField.class, true);
		StructureLevelInstance indicador = nivel(massa, "Indicador", null, responsavel, gerente.getId().toString(), inicio, "2026-01-01");
		String[] nomes = { "Ana", "Bruno", null, "" };
		for (int i = 0; i < nomes.length; i++) {
			String valor = nomes[i];
			if (i < 2) {
				User pessoa = cenario.membro(nomes[i] + "@a.edu.br", a, AccessLevels.COLABORATOR);
				pessoa.setName(nomes[i]);
				valor = cenario.salvar(pessoa).getId().toString();
			}
			StructureLevelInstance componente = nivel(massa, "Componente" + i, null, responsavel, valor, inicio, "2026-0" + (i + 2) + "-01");
			AggregateIndicator vinculo = massa.novo(AggregateIndicator.class);
			vinculo.setIndicator(indicador);
			vinculo.setAggregate(componente);
			cenario.salvar(vinculo);
			nivel(massa, "Filho" + i, indicador.getId(), responsavel, valor, inicio, "2026-0" + (i + 2) + "-02");
		}
		cenario.em(cenario.dominio(a, "a.edu.br")).como(gerente);
		cenario.executar(DocumentController.class, "exportLevelAttributes", indicador.getId());
		PdfReader pdf = new PdfReader(cenario.arquivoDaResposta());
		StringBuilder texto = new StringBuilder();
		for (int pagina = 1; pagina <= pdf.getNumberOfPages(); pagina++) {
			texto.append(PdfTextExtractor.getTextFromPage(pdf, pagina)).append("\n");
		}
		for (String linha : new String[] { "Componente0 Ana 01/02/2026", "Componente1 Bruno 01/03/2026", "Componente2 - 01/04/2026",
				"Componente3 - 01/05/2026", "Filho0 Ana 02/02/2026", "Filho1 Bruno 02/03/2026", "Filho2 - 02/04/2026", "Filho3 - 02/05/2026" }) {
			assertTrue(linha + " em " + texto, texto.toString().contains(linha));
		}
	}

	private Attribute campo(Massa massa, Class<?> tipo, boolean inicio) {
		Attribute campo = massa.novo(Attribute.class);
		campo.setType(tipo.getCanonicalName());
		campo.setBeginField(inicio);
		return cenario.salvar(campo);
	}

	private StructureLevelInstance nivel(Massa massa, String nome, Long pai, Attribute responsavel, String pessoa, Attribute inicio,
			String data) {
		StructureLevelInstance nivel = massa.novo(StructureLevelInstance.class);
		nivel.setName(nome);
		nivel.setParent(pai);
		cenario.salvar(nivel);
		AttributeInstance quem = massa.novo(AttributeInstance.class);
		quem.setAttribute(responsavel);
		quem.setLevelInstance(nivel);
		quem.setValue(pessoa);
		cenario.salvar(quem);
		AttributeInstance quando = massa.novo(AttributeInstance.class);
		quando.setAttribute(inicio);
		quando.setLevelInstance(nivel);
		quando.setValueAsDate(java.sql.Date.valueOf(data));
		cenario.salvar(quando);
		return nivel;
	}
}
