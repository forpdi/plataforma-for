package org.forpdi.core.company;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.nio.file.Path;
import java.nio.file.Files;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.junit.rules.TemporaryFolder;
import org.forpdi.planning.attribute.types.SelectPlan;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.Percentage;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.fields.OptionsField;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.fields.FieldsBS;
import org.forpdi.planning.fields.budget.Budget;
import org.forpdi.planning.fields.budget.BudgetElement;
import org.forpdi.planning.fields.schedule.ScheduleInstance;
import org.forpdi.planning.fields.schedule.ScheduleStructure;
import org.forpdi.planning.fields.schedule.ScheduleValues;
import org.forpdi.planning.fields.table.TableStructure;
import org.forpdi.planning.fields.table.TableValues;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.plan.PlanMacro;
import org.forpdi.planning.structure.StructureController;
import com.google.gson.JsonArray;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.system.Archive;
import org.forpdi.system.ArchiveBS;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.hibernate.criterion.Order;
import org.hibernate.criterion.Restrictions;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.Mockito;

import br.com.caelum.vraptor.observer.upload.UploadSizeLimit;
import br.com.caelum.vraptor.observer.upload.UploadedFile;

public class BackupAndRestoreTest {

	@Rule
	public Cenario cenario = new Cenario();
	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

	private Company a;
	private Company b;
	private CompanyDomain dominioA;
	private CompanyDomain dominioB;
	private User ana;
	private User bia;

	@Before
	public void preparar() {
		cenario.fixar(RestoreUpload.class, new RestoreUpload());
		a = cenario.instituicao("A");
		b = cenario.instituicao("B");
		dominioA = cenario.dominio(a, "a.edu.br");
		dominioB = cenario.dominio(b, "b.edu.br");
		ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		bia = cenario.membro("bia@b.edu.br", b, AccessLevels.COMPANY_ADMIN);
	}

	private byte[] exportarDeA() throws IOException {
		Massa massa = new Massa(cenario, a, ana).com("Attribute.type", ResponsibleField.class.getCanonicalName())
				.com("AttributeInstance.value", ana.getId().toString());
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(AttributeInstance.class);
		Archive arquivo = massa.com("Archive.name", "ata.pdf").um(Archive.class);
		massa.com("Attachment.name", "ata.pdf").com("Attachment.fileLink", ArchiveBS.linkOf(arquivo)).um(Attachment.class);
		massa.um(TableValues.class);
		massa.um(ScheduleValues.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		BackupAndRestoreHelper helper = cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class);
		helper.export(a, saida, Collections.singletonList(macro));
		cenario.novaRequisicao();
		return saida.toByteArray();
	}

	private Resposta enviar(byte[] conteudo) throws java.io.IOException {
		UploadedFile arquivo = Mockito.mock(UploadedFile.class);
		Mockito.when(arquivo.getFile()).thenReturn(new ByteArrayInputStream(conteudo));
		return cenario.executar(BackupAndRestoreController.class, "fbkupload", arquivo);
	}

	private Resposta restaurar() {
		return cenario.executar(BackupAndRestoreController.class, "restore");
	}

	private static byte[] zip(String nome, int tamanho) throws IOException {
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(saida)) {
			zip.putNextEntry(new ZipEntry(nome));
			zip.write(new byte[tamanho]);
			zip.closeEntry();
		}
		return saida.toByteArray();
	}

	@Test
	public void restauraEmOutraInstituicaoSemTrazerPessoasDaOrigem() throws Exception {
		Archive arquivoDeB = new Archive();
		arquivoDeB.setName("ata.pdf");
		arquivoDeB.setCompany(b);
		cenario.salvar(arquivoDeB);
		byte[] backup = alterar(exportarDeA(), "Attachment.json",
				json -> json.replaceAll("/plataforma-for/api/file/\\d+", ArchiveBS.linkOf(arquivoDeB)));
		cenario.em(dominioB).como(bia);
		assertTrue(enviar(backup).sucesso());
		Resposta resposta = restaurar();
		assertTrue(resposta.toString(), resposta.sucesso());

		List<?> planos = cenario.dao().newCriteria(Plan.class).createAlias("parent", "parent")
				.add(Restrictions.eq("parent.company", b)).list();
		assertEquals(1, planos.size());
		Attachment anexo = (Attachment) cenario.dao().newCriteria(Attachment.class)
				.createAlias("levelInstance", "levelInstance")
				.add(Restrictions.eq("levelInstance.plan", planos.get(0))).uniqueResult();
		assertNotNull(anexo);
		assertNull("A autoria é de quem não participa de B", anexo.getAuthor());
		assertTrue("O responsável não participa de B", cenario.dao().newCriteria(AttributeInstance.class)
				.createAlias("levelInstance", "levelInstance")
				.add(Restrictions.eq("levelInstance.plan", planos.get(0))).list().isEmpty());
		assertEquals("O arquivo só pode ser usado uma vez", 400, restaurar().status());
	}

	@Test
	public void restauraOResponsavelQueParticipaDaInstituicao() throws Exception {
		byte[] backup = exportarDeA();
		cenario.vincular(ana, b, AccessLevels.COLABORATOR);
		cenario.em(dominioB).como(bia);
		enviar(backup);
		assertTrue(restaurar().sucesso());
		AttributeInstance valor = (AttributeInstance) cenario.dao().newCriteria(AttributeInstance.class)
				.createAlias("levelInstance", "levelInstance").createAlias("levelInstance.plan", "plan")
				.createAlias("plan.parent", "macro").add(Restrictions.eq("macro.company", b)).uniqueResult();
		assertEquals(ana.getId().toString(), valor.getValue());
	}

	@Test
	public void anexoSoEhImportadoComOArquivoDele() throws Exception {
		Massa massa = new Massa(cenario, a, ana);
		Long macro = massa.um(PlanMacro.class).getId();
		Archive arquivo = massa.com("Archive.name", "ata.pdf").um(Archive.class);
		massa.com("Attachment.name", "ata.pdf").com("Attachment.fileLink", ArchiveBS.linkOf(arquivo)).um(Attachment.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));

		cenario.em(dominioB).como(bia);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		cenario.novaRequisicao();
		assertEquals("Em outra instituição, o link não abriria", 1, anexosDe(arquivo));

		cenario.em(dominioA).como(ana);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		cenario.novaRequisicao();
		assertEquals(2, anexosDe(arquivo));
	}

	@Test
	public void linkDaPastaPublicaNaoEhImportado() throws Exception {
		byte[] backup = alterar(exportarDeA(), "Attachment.json",
				json -> json.replaceAll("/plataforma-for/api/file/\\d+", "/upload/levelinstance-5_0.pdf"));
		cenario.em(dominioA).como(ana);
		assertTrue(enviar(backup).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(0, cenario.dao().newCriteria(Attachment.class).add(Restrictions.like("fileLink", "/upload/%")).list()
				.size());
	}

	private int anexosDe(Archive arquivo) {
		return cenario.dao().newCriteria(Attachment.class).add(Restrictions.eq("fileLink", ArchiveBS.linkOf(arquivo)))
				.list().size();
	}

	/** Importa um backup que cita as imagens com os nomes antigos. Só a -.png tem a cópia com o nome novo. */
	private String importarComImagens(String daInstituicao) throws Exception {
		System.setProperty("store.files", pasta.getRoot().getPath());
		try {
			Path publica = pasta.newFolder().toPath();
			cenario.parametroDeContexto("ARQUIVO_UPLOAD_FORPDI", publica.toString());
			Files.writeString(pasta.getRoot().toPath().resolve(".imagens-antigas"),
					"-.png\t0f8fad5b-d9cb-469f-a165-70867728950e.png\n-.gif\t7c9e6679-7425-40de-944b-e07fc1f90ae7.gif\n"
							+ "-.png (2).gif\t16fd2706-8baf-433b-82eb-8c7fada847da.gif\n");
			Files.writeString(publica.resolve("0f8fad5b-d9cb-469f-a165-70867728950e.png"), "imagem");
			Files.writeString(publica.resolve("-.png (1).gif"), "outra imagem, que ainda não mudou de nome");
			byte[] backup = alterar(exportarDeA(), "PlanMacro.json",
					json -> json.replaceFirst("\\{", "{\"description\": \"![a](/upload/-.png) ![b](/upload/-.gif) ![c](/upload/-.png (1).gif)"
							+ " ![d](/upload/-.png (2).gif)\","));
			backup = alterar(backup, "Company.json", json -> json.replaceFirst("\"name\": *\"[^\"]*\"", "\"name\": \"" + daInstituicao + "\" "));
			cenario.em(dominioB).como(bia);
			assertTrue(enviar(backup).sucesso());
			assertTrue(restaurar().sucesso());
			return ultimo(PlanMacro.class).getDescription();
		} finally {
			System.clearProperty("store.files");
		}
	}

	/** Quem importa um backup da versão antiga não pode depender de alguém reiniciar o servidor para ver as imagens. */
	@Test
	public void asImagensDeUmBackupAntigoSaoAchadas() throws Exception {
		assertEquals("A que não tem a cópia não muda", "![a](/upload/0f8fad5b-d9cb-469f-a165-70867728950e.png) ![b](/upload/-.gif)"
				+ " ![c](/upload/-.png (1).gif) ![d](/upload/-.png (2).gif)", importarComImagens(a.getName()));
	}

	/** Os servidores usavam os mesmos nomes: trocar mostraria a imagem de outra instituição. */
	@Test
	public void asImagensDeUmBackupDeOutroServidorNaoSaoConfundidas() throws Exception {
		assertEquals("![a](/upload/-.png) ![b](/upload/-.gif) ![c](/upload/-.png (1).gif) ![d](/upload/-.png (2).gif)",
				importarComImagens("Outra universidade"));
	}

	@Test
	public void planoDeOutraInstituicaoNaoGeraUmArquivoPelaMetade() throws Exception {
		Long deA = new Massa(cenario, a, ana).um(PlanMacro.class).getId();
		Long deB = new Massa(cenario, b, bia).um(PlanMacro.class).getId();
		cenario.em(dominioA).como(ana);
		Resposta resposta = cenario.executar(BackupAndRestoreController.class, "export", deA + "," + deB);
		assertEquals(resposta.toString(), 400, resposta.status());
		assertEquals(0, cenario.arquivoDaResposta().length);
		cenario.violacoes().clear();
		cenario.em(dominioA).como(ana);
		cenario.executar(BackupAndRestoreController.class, "export", deA.toString());
		assertTrue(new String(cenario.arquivoDaResposta(), StandardCharsets.ISO_8859_1).startsWith("PK"));
	}

	@Test
	public void opcoesDeUmaColunaContinuamLigadasAEla() throws Exception {
		Massa massa = new Massa(cenario, a, ana);
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(StructureLevelInstance.class);
		TableStructure coluna = massa.um(TableStructure.class);
		massa.com("OptionsField.columnId", coluna.getId()).com("OptionsField.label", "Opção").um(OptionsField.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));

		cenario.em(dominioB).como(bia);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		Resposta resposta = restaurar();
		assertTrue(resposta.toString(), resposta.sucesso());
		List<?> opcoes = cenario.dao().newCriteria(OptionsField.class).add(Restrictions.eq("label", "Opção"))
				.add(Restrictions.ne("columnId", coluna.getId())).list();
		assertEquals(1, opcoes.size());
		OptionsField restaurada = (OptionsField) opcoes.get(0);
		assertEquals(restaurada.getAttributeId(), cenario.dao().exists(restaurada.getColumnId(), TableStructure.class)
				.getTableFields().getAttributeId());
	}

	@Test
	public void objetosAninhadosNoArquivoSaoIgnorados() throws Exception {
		Massa deB = new Massa(cenario, b, bia);
		Long cronogramaDeB = deB.um(ScheduleInstance.class).getId();
		Long estruturaDeB = deB.um(ScheduleStructure.class).getId();
		byte[] backup = alterar(exportarDeA(), "ScheduleInstance.json", json -> json.replaceFirst("\\{",
				"{\"scheduleValues\":[{\"value\":\"de A\",\"scheduleInstance\":{\"id\":" + cronogramaDeB
						+ "},\"scheduleStructure\":{\"id\":" + estruturaDeB + "}}],"));
		cenario.em(dominioA).como(ana);
		assertTrue(enviar(backup).sucesso());
		Resposta resposta = restaurar();
		assertTrue(resposta.toString(), resposta.sucesso());
		assertTrue(cenario.dao().newCriteria(ScheduleValues.class).add(Restrictions.eq("value", "de A")).list().isEmpty());
	}

	/** Os ids do arquivo são do sistema de origem. Aqui, eles podem ser de outra pessoa e de outro plano. */
	@Test
	public void idsGuardadosComoTextoSaoConvertidos() throws Exception {
		Massa massa = new Massa(cenario, a, ana).com("TableStructure.type", ResponsibleField.class.getCanonicalName())
				.com("TableValues.value", ana.getId().toString());
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(StructureLevelInstance.class);
		massa.um(TableValues.class);
		Long plano = massa.um(Plan.class).getId();
		massa.com("DocumentAttribute.type", SelectPlan.class.getCanonicalName()).com("DocumentAttribute.value", plano.toString())
				.com("DocumentAttribute.valueAsNumber", plano.doubleValue()).um(DocumentAttribute.class); // como a tela grava
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));
		byte[] backup = alterar(saida.toByteArray(), "TableValues.json",
				json -> json.replaceAll("\"value\":\\s*\"" + ana.getId() + "\"", "\"value\":\"" + bia.getId() + "\""));

		cenario.em(dominioB).como(bia);
		assertTrue(enviar(backup).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals("Ana não participa de B, e o id do arquivo é de outra pessoa", "", ultimo(TableValues.class).getValue());
		Plan importado = ultimo(Plan.class);
		assertTrue(importado.getId() > plano);
		assertEquals(importado.getId().toString(), ultimo(DocumentAttribute.class).getValue());
		assertEquals(importado.getId().doubleValue(), ultimo(DocumentAttribute.class).getValueAsNumber(), 0);

		cenario.vincular(ana, b, AccessLevels.COLABORATOR);
		cenario.como(bia);
		assertTrue(enviar(backup).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(ana.getId().toString(), ultimo(TableValues.class).getValue());

		byte[] semPlano = alterar(backup, "DocumentAttribute.json",
				json -> json.replaceAll("\"value\":\\s*\"" + plano + "\"", "\"value\":\"999\""));
		assertTrue(enviar(semPlano).sucesso());
		assertTrue(restaurar().sucesso());
		assertNull("Não aponta para um plano alheio", ultimo(DocumentAttribute.class).getValue());
		assertNull(ultimo(DocumentAttribute.class).getValueAsNumber());
	}

	@Test
	public void cadaResponsavelDoMesmoNivelContinuaOMesmo() throws Exception {
		User carla = cenario.membro("carla@a.edu.br", a, AccessLevels.COLABORATOR);
		Massa massa = new Massa(cenario, a, ana).com("Attribute.type", ResponsibleField.class.getCanonicalName())
				.com("AttributeInstance.value", ana.getId().toString())
				.com("TableStructure.type", ResponsibleField.class.getCanonicalName())
				.com("TableValues.value", carla.getId().toString());
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(AttributeInstance.class);
		massa.um(TableValues.class);
		for (String valor : new String[] { carla.getId().toString(), null }) {
			AttributeInstance outro = massa.novo(AttributeInstance.class);
			outro.setAttribute(cenario.salvar(massa.novo(Attribute.class)));
			outro.setValue(valor);
			cenario.salvar(outro);
		}
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));

		cenario.em(dominioA).como(ana);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(Arrays.asList(ana.getId().toString(), carla.getId().toString(), null), responsaveisDoUltimoPlano());
		assertEquals(carla.getId().toString(), ultimo(TableValues.class).getValue());
		assertEquals(ana.getId().toString(), responsavelNaTela());

		// Uma versão anterior só guarda um e-mail por nível, e não dá para saber de quem ele é.
		byte[] antigo = saida.toByteArray();
		for (String nome : new String[] { "AttributeInstance.json", "TableValues.json" }) {
			antigo = alterar(antigo, nome, json -> json.replaceAll("\"exportResponsibleMail\":\\s*\"[^\"]*\",?", ""));
		}
		cenario.em(dominioA).como(ana);
		assertTrue(enviar(antigo).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(Collections.singletonList(null), responsaveisDoUltimoPlano());
		assertEquals("", ultimo(TableValues.class).getValue());
	}

	private BudgetElement elemento(Company company, String subacao, double valor) {
		BudgetElement elemento = new BudgetElement();
		elemento.setSubAction(subacao);
		elemento.setBudgetLoa(valor);
		elemento.setBalanceAvailable(valor);
		elemento.setCompany(company);
		return cenario.salvar(elemento);
	}

	private void assertElemento(BudgetElement elemento, double saldo, long vinculos) {
		cenario.novaRequisicao();
		BudgetElement gravado = cenario.dao().exists(elemento.getId(), BudgetElement.class);
		assertEquals(saldo, gravado.getBalanceAvailable(), 0.001);
		assertEquals(Long.valueOf(vinculos), gravado.getLinkedObjects());
	}

	@Test
	public void elementosOrcamentariosDeMesmoNomeSaoReaproveitados() throws Exception {
		BudgetElement deB = elemento(b, "bólsas", 500);
		Massa massa = new Massa(cenario, a, ana).com("BudgetElement.subAction", "Bolsas").com("Budget.subAction", "Bolsas")
				.com("BudgetElement.budgetLoa", 1000.0).com("BudgetElement.balanceAvailable", 700.0)
				.com("BudgetElement.linkedObjects", 1L).com("Budget.committed", 300.0);
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(Budget.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));

		cenario.em(dominioA).como(ana);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(1, cenario.dao().newCriteria(BudgetElement.class).add(Restrictions.eq("company", a)).list().size());
		assertElemento(massa.um(BudgetElement.class), 400, 2);
		cenario.em(dominioA).como(ana);
		assertEquals(1, cenario.executarBS(FieldsBS.class).getBudgets(massa.um(StructureLevelInstance.class)).size());

		cenario.em(dominioB).como(bia);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		assertElemento(deB, 200, 1);
		assertEquals("O banco não diferencia maiúsculas nem acentos", "bólsas", ultimo(Budget.class).getSubAction());
	}

	@Test
	public void elementoNovoNaoLevaOSaldoGastoPorOutrosPlanos() throws Exception {
		Massa massa = new Massa(cenario, a, ana).com("BudgetElement.budgetLoa", 1000.0)
				.com("BudgetElement.balanceAvailable", 100.0).com("BudgetElement.linkedObjects", 5L).com("Budget.committed", 300.0);
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(Budget.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));
		cenario.em(dominioB).como(bia);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		assertElemento(ultimo(BudgetElement.class), 700, 1);
	}

	/** Um arquivo de uma versão anterior pode trazer orçamentos de níveis que não estão nele. */
	@Test
	public void orcamentoDeNivelForaDoArquivoEhIgnorado() throws Exception {
		Massa massa = new Massa(cenario, a, ana);
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(Budget.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));
		cenario.em(dominioA).como(ana);
		assertTrue(enviar(alterar(saida.toByteArray(), "Budget.json",
				json -> json.replaceAll("(\"exportStructureLevelInstanceId\":\\s*)\\d+", "$1999999"))).sucesso());
		Resposta resposta = restaurar();
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(1, cenario.dao().newCriteria(Budget.class).list().size());
	}

	@Test
	public void planoSemMetasNaoLevaOsOrcamentosDosOutros() throws Exception {
		Massa massa = new Massa(cenario, a, ana);
		massa.um(Budget.class);
		Long semMetas = cenario.salvar(massa.novo(PlanMacro.class)).getId();
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(semMetas));
		cenario.em(dominioA).como(ana);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		Resposta resposta = restaurar();
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(1, cenario.dao().newCriteria(Budget.class).list().size());
	}

	/** Um arquivo exportado por uma versão anterior tem 0,05 para "5%". */
	@Test
	public void porcentagemDeArquivoAntigoEhConvertida() throws Exception {
		Massa massa = new Massa(cenario, a, ana).com("Attribute.type", Percentage.class.getCanonicalName())
				.com("AttributeInstance.value", "5%").com("AttributeInstance.valueAsNumber", 0.05);
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(AttributeInstance.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));
		cenario.em(dominioA).como(ana);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(5, ultimo(AttributeInstance.class).getValueAsNumber(), 0.0001);
	}

	@Test
	public void nivelSemResponsavelNaoImpedeAExportacao() throws Exception {
		Massa massa = new Massa(cenario, a, ana).com("Attribute.type", ResponsibleField.class.getCanonicalName())
				.com("AttributeInstance.value", null);
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(AttributeInstance.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));
		cenario.em(dominioA).como(ana);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(Collections.singletonList(null), responsaveisDoUltimoPlano());
	}

	/** O primeiro responsável do último plano, como a rota da tela o devolve. */
	private String responsavelNaTela() {
		StructureLevelInstance nivel = ultimo(StructureLevelInstance.class);
		cenario.em(dominioA).como(ana);
		Resposta resposta = cenario.executar(StructureController.class, "retrieveLevelAttributes", nivel.getId());
		assertTrue(resposta.toString(), resposta.sucesso());
		JsonArray campos = resposta.dados().getAsJsonObject().getAsJsonObject("level").getAsJsonArray("attributes");
		return campos.get(0).getAsJsonObject().getAsJsonObject("attributeInstance").get("value").getAsString();
	}

	private List<String> responsaveisDoUltimoPlano() {
		Plan plano = ultimo(Plan.class);
		return cenario.dao().findByCriteria(cenario.dao().newCriteria(AttributeInstance.class).createAlias("levelInstance", "nivel")
				.add(Restrictions.eq("nivel.plan", plano)).addOrder(Order.asc("id")), AttributeInstance.class).stream()
				.map(AttributeInstance::getValue).collect(Collectors.toList());
	}

	@Test
	public void responsaveisDoDocumentoEDoCronogramaSaoReconhecidosPeloEmail() throws Exception {
		Massa massa = new Massa(cenario, a, ana).com("ScheduleStructure.type", ResponsibleField.class.getCanonicalName())
				.com("ScheduleValues.value", ana.getId().toString())
				.com("DocumentAttribute.type", ResponsibleField.class.getCanonicalName())
				.com("DocumentAttribute.value", ana.getId().toString());
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(StructureLevelInstance.class);
		massa.um(ScheduleValues.class);
		Long campo = massa.um(DocumentAttribute.class).getId();
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));

		cenario.em(dominioA).como(ana);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(ana.getId().toString(), ultimo(ScheduleValues.class).getValue());
		assertTrue(ultimo(DocumentAttribute.class).getId() > campo);
		assertEquals(ana.getId().toString(), ultimo(DocumentAttribute.class).getValue());

		cenario.em(dominioB).como(bia);
		assertTrue(enviar(saida.toByteArray()).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals("Ana não participa de B", "", ultimo(ScheduleValues.class).getValue());
		assertNull("Ana não participa de B", ultimo(DocumentAttribute.class).getValue());
	}

	/** Até a versão anterior, o e-mail do responsável só ia no arquivo pelos níveis do plano. */
	@Test
	public void responsavelDeTabelaDeUmaVersaoAnteriorEhAchadoPelosNiveis() throws Exception {
		Massa massa = new Massa(cenario, a, ana).com("Attribute.type", ResponsibleField.class.getCanonicalName())
				.com("AttributeInstance.value", ana.getId().toString())
				.com("TableStructure.type", ResponsibleField.class.getCanonicalName())
				.com("TableValues.value", ana.getId().toString());
		Long macro = massa.um(PlanMacro.class).getId();
		massa.um(AttributeInstance.class);
		massa.um(TableValues.class);
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		cenario.em(dominioA).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));
		byte[] antigo = alterar(saida.toByteArray(), "TableValues.json",
				json -> json.replaceAll("\"exportResponsibleMail\":\\s*\"[^\"]*\",?", ""));

		cenario.em(dominioA).como(ana);
		assertTrue(enviar(antigo).sucesso());
		assertTrue(restaurar().sucesso());
		assertEquals(ana.getId().toString(), ultimo(TableValues.class).getValue());
	}

	private <E extends java.io.Serializable> E ultimo(Class<E> tipo) {
		cenario.novaRequisicao();
		return cenario.dao().findByCriteria(cenario.dao().newCriteria(tipo).addOrder(Order.desc("id")).setMaxResults(1), tipo)
				.get(0);
	}

	private static byte[] alterar(byte[] backup, String nome, UnaryOperator<String> alteracao) throws IOException {
		ByteArrayOutputStream saida = new ByteArrayOutputStream();
		boolean alterado = false;
		try (ZipInputStream entrada = new ZipInputStream(new ByteArrayInputStream(backup));
				ZipOutputStream zip = new ZipOutputStream(saida)) {
			for (ZipEntry item = entrada.getNextEntry(); item != null; item = entrada.getNextEntry()) {
				String conteudo = new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
				zip.putNextEntry(new ZipEntry(item.getName()));
				String novo = item.getName().equals(nome) ? alteracao.apply(conteudo) : conteudo;
				alterado |= !novo.equals(conteudo);
				zip.write(novo.getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
		}
		assertTrue("O arquivo " + nome + " não foi alterado", alterado);
		return saida.toByteArray();
	}

	@Test
	public void arquivoEnviadoNaoServeParaOutraInstituicao() throws Exception {
		byte[] backup = exportarDeA();
		cenario.vincular(ana, b, AccessLevels.COMPANY_ADMIN);
		cenario.em(dominioA).como(ana);
		assertTrue(enviar(backup).sucesso());
		cenario.em(dominioB);
		assertEquals(400, restaurar().status());
	}

	/** O mesmo valor está em LimitRequestBody, conferido em frontend-web/conf/apache.test.mjs. */
	@Test
	public void limiteAnunciadoEhODoServidor() throws Exception {
		UploadSizeLimit limite = BackupAndRestoreController.class.getMethod("fbkupload", UploadedFile.class)
				.getAnnotation(UploadSizeLimit.class);
		assertEquals(10485760, limite.sizeLimit());
		assertEquals(10485760, limite.fileSizeLimit());
	}

	@Test
	public void recusaArquivoInvalidoOuGrandeDemais() throws Exception {
		cenario.em(dominioA).como(ana);
		enviar("não é um zip".getBytes(StandardCharsets.UTF_8));
		assertEquals(400, restaurar().status());
		for (String nome : new String[] { "../PlanMacro.json", "PlanMacro.sh", "/tmp/PlanMacro.json" }) {
			assertRecusado(zip(nome, 10), 1000);
		}
		assertRecusado(zip("PlanMacro.json", 100000), 99999);
		assertEquals(100000, BackupArchive.read(new ByteArrayInputStream(zip("PlanMacro.json", 100000)), 100000)
				.json(PlanMacro.class).length());
	}

	private static void assertRecusado(byte[] conteudo, long limite) throws IOException {
		try {
			BackupArchive.read(new ByteArrayInputStream(conteudo), limite);
		} catch (IllegalArgumentException ex) {
			return;
		}
		fail("Aceitou um backup inválido");
	}

	/** O zip pode ser cortado entre dois arquivos dele. */
	@Test
	public void recusaUmArquivoCortado() throws Exception {
		byte[] inteiro = exportarDeA();
		int cortados = 0;
		for (int i = 1; i < inteiro.length - 4; i++) {
			if (inteiro[i] == 'P' && inteiro[i + 1] == 'K' && inteiro[i + 2] < 7) {
				assertRecusado(Arrays.copyOf(inteiro, i), BackupArchive.MAX_CONTENT_SIZE);
				cortados++;
			}
		}
		assertTrue("Início de cada arquivo e do índice", cortados > 5);
		assertRecusado(Arrays.copyOf(inteiro, inteiro.length - 1), BackupArchive.MAX_CONTENT_SIZE);
	}

	@Test
	public void umErroNoMeioDaExportacaoNaoEntregaUmArquivo() throws Exception {
		Long macro = new Massa(cenario, a, ana).um(PlanMacro.class).getId();
		BackupAndRestoreHelper falha = Mockito.mock(BackupAndRestoreHelper.class);
		Mockito.doAnswer(chamada -> {
			chamada.<java.io.OutputStream>getArgument(1).write(new byte[100000]);
			throw new IOException("falha");
		}).when(falha).export(Mockito.any(), Mockito.any(), Mockito.any());
		cenario.fixar(BackupAndRestoreHelper.class, falha);
		cenario.em(dominioA).como(ana);
		assertEquals(400, cenario.executar(BackupAndRestoreController.class, "export", macro.toString()).status());
		assertEquals(0, cenario.arquivoDaResposta().length);
	}

	/** As linhas de outro PDI, na mesma estrutura, não podem ir junto nem aparecer em todos os níveis de quem importa. */
	@Test
	public void cadaLinhaContinuaNoProprioNivel() throws Exception {
		Massa massa = new Massa(cenario, a, ana);
		Long macro = massa.um(PlanMacro.class).getId();
		StructureLevelInstance nivel = massa.um(StructureLevelInstance.class);
		Plan outroPlano = massa.novo(Plan.class);
		outroPlano.setParent(cenario.salvar(massa.novo(PlanMacro.class)));
		StructureLevelInstance deOutroPdi = massa.novo(StructureLevelInstance.class);
		deOutroPdi.setPlan(cenario.salvar(outroPlano));
		cenario.salvar(deOutroPdi);
		ScheduleInstance linha = massa.um(ScheduleValues.class).getScheduleInstance();
		for (boolean doPdi : new boolean[] { false, true }) {
			ScheduleInstance gravada = cenario.dao().exists(linha.getId(), ScheduleInstance.class);
			gravada.setLevelInstanceId((doPdi ? nivel : deOutroPdi).getId());
			cenario.dao().persist(gravada);
			cenario.novaRequisicao();
			int antes = cenario.dao().newCriteria(ScheduleInstance.class).list().size();
			ByteArrayOutputStream saida = new ByteArrayOutputStream();
			cenario.em(dominioA).como(ana).executarBS(BackupAndRestoreHelper.class).export(a, saida, Collections.singletonList(macro));
			assertTrue(enviar(saida.toByteArray()).sucesso());
			Resposta resposta = restaurar();
			assertTrue(resposta.toString(), resposta.sucesso());
			assertEquals(antes + (doPdi ? 1 : 0), cenario.dao().newCriteria(ScheduleInstance.class).list().size());
		}
		assertEquals(ultimo(StructureLevelInstance.class).getId(), ultimo(ScheduleInstance.class).getLevelInstanceId());
	}
}
