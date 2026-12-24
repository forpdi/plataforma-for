package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;

import org.forpdi.core.company.BackupAndRestoreController;
import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.jobs.EmailSenderTask;
import org.forpdi.core.jobs.NotificationEmail;
import org.forpdi.core.notification.NotificationBS;
import org.forpdi.core.notification.NotificationType;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.fields.FieldsController;
import org.forpdi.planning.fields.attachment.Attachment;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forpdi.testes.Resposta;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.item.FieldSubItem;
import org.forrisco.core.item.Item;
import org.forrisco.core.item.ItemController;
import org.forrisco.core.item.PlanRiskItem;
import org.forrisco.core.item.PlanRiskItemController;
import org.forrisco.core.item.PlanRiskSubItem;
import org.forrisco.core.item.SubItem;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.plan.PlanRiskController;
import org.forrisco.core.policy.Policy;
import org.forrisco.core.policy.PolicyController;
import org.forrisco.core.item.PlanRiskItemField;
import org.forrisco.core.item.PlanRiskSubItemField;
import org.forrisco.core.process.Process;
import org.forrisco.core.process.ProcessController;
import org.forrisco.core.unit.Unit;
import org.forrisco.core.unit.UnitController;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import br.com.caelum.vraptor.observer.upload.UploadedFile;

public class ArchiveBSTest {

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
		System.setProperty("store.files", pasta.getRoot().getPath() + "/privado");
		a = cenario.instituicao("A");
		b = cenario.instituicao("B");
		dominioA = cenario.dominio(a, "a.edu.br");
		dominioB = cenario.dominio(b, "b.edu.br");
		ana = cenario.membro("ana@a.edu.br", a, AccessLevels.COLABORATOR);
		bia = cenario.membro("bia@b.edu.br", b, AccessLevels.COLABORATOR);
	}

	@After
	public void limpar() {
		System.clearProperty("store.files");
	}

	private Resposta enviar(String nome, String conteudo) throws java.io.IOException {
		UploadedFile arquivo = Mockito.mock(UploadedFile.class);
		Mockito.when(arquivo.getFileName()).thenReturn(nome);
		Mockito.when(arquivo.getFile()).thenReturn(new ByteArrayInputStream(conteudo.getBytes(StandardCharsets.UTF_8)));
		return cenario.executar(BackupAndRestoreController.class, "uploadFile", arquivo);
	}

	private int baixar(Long id) {
		return cenario.executar(BackupAndRestoreController.class, "readFile", id).status();
	}

	@Test
	public void anexoSoEhEntregueParaAInstituicaoDona() throws java.io.IOException {
		assertEquals(401, enviar("ata.txt", "x").status());

		cenario.em(dominioA).como(ana);
		Resposta resposta = enviar("ata.txt", "da instituição A");
		assertTrue(resposta.toString(), resposta.sucesso());
		assertFalse(resposta.corpo(), resposta.corpo().contains("storedName"));
		Long id = resposta.dados().getAsJsonObject().get("id").getAsLong();
		assertEquals(200, baixar(id));

		cenario.em(dominioB).como(bia);
		assertEquals(404, baixar(id));
		Resposta mesmoNome = enviar("ata.txt", "da instituição B");
		assertFalse("Nomes iguais não compartilham o arquivo",
				id.equals(mesmoNome.dados().getAsJsonObject().get("id").getAsLong()));
	}

	@Test
	public void recusaTiposNaoPermitidos() throws java.io.IOException {
		cenario.em(dominioA).como(ana);
		assertEquals(400, enviar("pagina.html", "<script>").status());
	}

	@Test
	public void anexoAntigoComDonoContinuaDisponivelParaEle() throws Exception {
		Archive antigo = anexoAntigo(a);
		cenario.em(dominioB).como(bia);
		assertEquals(404, baixar(antigo.getId()));
		cenario.em(dominioA).como(ana);
		assertEquals(200, baixar(antigo.getId()));
	}

	@Test
	public void citarUmAnexoSemDonoNaoDaAcessoAEle() throws Exception {
		Archive antigo = anexoAntigo(null);
		new Massa(cenario, b, bia).com("Process.file", antigo)
				.com("FieldItem.fileLink", "/plataforma-for/api/file/" + antigo.getId()).um(FieldItem.class);
		cenario.em(dominioB).como(bia);
		assertEquals(404, baixar(antigo.getId()));
		cenario.novaRequisicao();
		assertNull(cenario.dao().exists(antigo.getId(), Archive.class).getCompany());
	}

	private Archive anexoAntigo(Company dona) throws java.io.IOException {
		File privada = new File(pasta.getRoot(), "privado");
		privada.mkdir();
		Files.write(new File(privada, "x.antigo").toPath(), new byte[] { 1 });
		Archive antigo = new Archive();
		antigo.setName("antigo.pdf");
		antigo.setStoredName("x.antigo");
		antigo.setCompany(dona);
		return cenario.salvar(antigo);
	}

	@Test
	public void emailNaoAnexaArquivoEscolhidoPeloNome() throws Exception {
		EmailSenderTask fila = cenario.fixar(EmailSenderTask.class, Mockito.mock(EmailSenderTask.class));
		cenario.em(dominioA).como(ana);
		Archive forjado = new Archive();
		forjado.setId(999L);
		forjado.setName("../../../../etc/passwd");
		cenario.executarBS(NotificationBS.class).sendAttachedNotificationEmail(
				NotificationType.FORRISCO_PROCESS_CREATED, "texto", "aux", ana, null, forjado);

		ArgumentCaptor<NotificationEmail> email = ArgumentCaptor.forClass(NotificationEmail.class);
		Mockito.verify(fila).add(email.capture());
		assertNull(email.getValue().getAttachment());
	}

	private Resposta anexar(StructureLevelInstance nivel, String link) {
		Attachment anexo = new Attachment();
		anexo.setName("outro nome.pdf");
		anexo.setFileLink(link);
		anexo.setLevelInstance(nivel);
		return cenario.executar(FieldsController.class, "saveAttachment", anexo);
	}

	private Long enviado(String nome) throws java.io.IOException {
		Resposta resposta = enviar(nome, "%PDF-1.4");
		assertTrue(resposta.toString(), resposta.sucesso());
		return resposta.dados().getAsJsonObject().get("id").getAsLong();
	}

	@Test
	public void anexoDoPlanoFicaNaPastaPrivada() throws Exception {
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		StructureLevelInstance nivel = new Massa(cenario, a, gerente).um(StructureLevelInstance.class);
		cenario.em(dominioB).como(bia);
		String deOutra = "/plataforma-for/api/file/" + enviado("de b.pdf");

		cenario.em(dominioA).como(gerente);
		Long arquivo = enviado("ata.pdf");
		Resposta resposta = anexar(nivel, "/plataforma-for/api/file/" + arquivo);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals("O nome é o do arquivo enviado", "ata.pdf",
				resposta.dados().getAsJsonObject().get("name").getAsString());
		for (String link : new String[] { deOutra, "/upload/ata.pdf", "https://a.edu.br/plataforma-for/api/file/" + arquivo,
				"/plataforma-for/api/file/999", "/plataforma-for/api/file/" + arquivo + "/../1", "javascript:x", null }) {
			assertEquals(link, 400, anexar(nivel, link).status());
		}

		assertEquals(200, baixar(arquivo));
		assertEquals(401, cenario.anonimo().executar(BackupAndRestoreController.class, "readFile", arquivo).status());
		cenario.em(dominioB).como(bia);
		assertEquals(404, baixar(arquivo));

		cenario.em(dominioA).como(gerente);
		Long segundo = anexar(nivel, "/plataforma-for/api/file/" + arquivo).dados().getAsJsonObject().get("id").getAsLong();
		assertTrue(cenario.enviarJson(FieldsController.class, "deleteListOfAttachment", "{\"attachmentList\":{\"list\":["
				+ resposta.dados().getAsJsonObject().get("id") + "],\"total\":1}}").sucesso());
		assertEquals("Ainda usado pelo segundo anexo", 200, baixar(arquivo));
		assertTrue(cenario.executar(FieldsController.class, "deleteAttachment", segundo).sucesso());
		assertEquals(404, baixar(arquivo));
		assertEquals("Os dois arquivos continuam no disco", 2, new File(pasta.getRoot(), "privado").list().length);
	}

	@Test
	public void anexoUsadoEmOutroLugarContinuaAbrindo() throws Exception {
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		Massa massa = new Massa(cenario, a, gerente);
		StructureLevelInstance nivel = massa.um(StructureLevelInstance.class);
		cenario.em(dominioA).como(gerente);
		for (Class<? extends Serializable> tipo : Arrays.<Class<? extends Serializable>>asList(FieldItem.class,
				FieldSubItem.class, PlanRiskItemField.class, PlanRiskSubItemField.class, Process.class)) {
			Long arquivo = enviado("ata.pdf");
			String link = "/plataforma-for/api/file/" + arquivo;
			cenario.salvar(massa.com(tipo.getSimpleName() + ".fileLink", "https://a.edu.br" + link).novo(tipo));
			Resposta resposta = anexar(nivel, link);
			assertTrue(cenario.executar(FieldsController.class, "deleteAttachment",
					resposta.dados().getAsJsonObject().get("id").getAsLong()).sucesso());
			assertEquals(tipo.getSimpleName(), 200, baixar(arquivo));
		}
	}

	@Test
	public void anexoDeProcessoSemLinkContinuaEmUso() throws Exception {
		cenario.em(dominioA).como(ana);
		Long arquivo = enviado("ata.pdf");
		cenario.salvar(new Massa(cenario, a, ana).com("Process.file", cenario.dao().exists(arquivo, Archive.class))
				.com("Process.fileLink", "").novo(Process.class));
		cenario.executarBS(ArchiveBS.class).deleteIfUnused("/plataforma-for/api/file/" + arquivo);
		assertEquals(200, baixar(arquivo));
	}

	@Test
	public void nomeDoArquivoPerdeOsEmojis() throws Exception {
		cenario.em(dominioA).como(ana);
		Resposta resposta = enviar("ata " + new String(Character.toChars(0x1F600)) + " ação.pdf", "%PDF-1.4");
		assertEquals("ata  ação.pdf", resposta.dados().getAsJsonObject().get("name").getAsString());
	}

	private String link(Long arquivo) {
		return "https://a.edu.br/plataforma-for/api/file/" + arquivo;
	}

	@Test
	public void arquivoDoProcessoExcluidoOuTrocadoDeixaDeAbrir() throws Exception {
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Unit unidade = new Massa(cenario, a, chefe).um(Unit.class);
		cenario.em(dominioA).como(chefe);
		Long primeiro = enviado("primeiro.pdf");
		Long segundo = enviado("segundo.pdf");
		Resposta criado = cenario.executar(ProcessController.class, "saveProcess", processo(null, unidade, primeiro));
		assertTrue(criado.toString(), criado.sucesso());
		Long id = criado.dados().getAsJsonObject().get("id").getAsLong();

		assertTrue(cenario.executar(ProcessController.class, "updateProcess", processo(id, unidade, primeiro)).sucesso());
		assertEquals("Editar sem trocar o arquivo", 200, baixar(primeiro));
		assertTrue(cenario.executar(ProcessController.class, "updateProcess", processo(id, unidade, segundo)).sucesso());
		assertEquals(404, baixar(primeiro));
		assertEquals(200, baixar(segundo));
		assertTrue(cenario.executar(ProcessController.class, "deleteProcesses", id).sucesso());
		assertEquals(404, baixar(segundo));
		assertEquals("A exclusão é lógica", 2, new File(pasta.getRoot(), "privado").list().length);
	}

	private Process processo(Long id, Unit unidade, Long arquivo) {
		Archive anexo = new Archive();
		anexo.setId(arquivo);
		Process processo = new Process();
		processo.setId(id);
		processo.setName("Processo");
		processo.setObjective("Objetivo");
		processo.setUnit(unidade);
		processo.setRelatedUnits(new ArrayList<>());
		processo.setFile(anexo);
		processo.setFileLink(this.link(arquivo));
		return processo;
	}

	@Test
	public void arquivoDoItemSoDeixaDeAbrirQuandoOCampoSai() throws Exception {
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Item item = new Massa(cenario, a, chefe).um(Item.class);
		cenario.em(dominioA).como(chefe);
		Long arquivo = enviado("ata.pdf");
		assertTrue(editarItem(item, campo(arquivo)).sucesso());
		assertTrue("A tela reenvia todos os campos", editarItem(item, campo(arquivo)).sucesso());
		assertEquals(200, baixar(arquivo));
		assertTrue(editarItem(item).sucesso());
		assertEquals(404, baixar(arquivo));

		Long outro = enviado("outra.pdf");
		assertTrue(editarItem(item, campo(outro)).sucesso());
		assertTrue(cenario.executar(ItemController.class, "deleteItem", item.getId()).sucesso());
		assertEquals(404, baixar(outro));
	}

	private FieldItem campo(Long arquivo) {
		FieldItem campo = new FieldItem();
		campo.setValue("Anexo");
		campo.setDescription("ata.pdf");
		campo.setFileLink(this.link(arquivo));
		return campo;
	}

	private Resposta editarItem(Item item, FieldItem... campos) {
		Item pedido = new Item();
		pedido.setId(item.getId());
		pedido.setName("Item");
		pedido.setFieldItem(new ArrayList<>(Arrays.asList(campos)));
		return cenario.executar(ItemController.class, "updateItem", pedido);
	}

	/** Uma rota que faz o registro deixar de citar o arquivo. */
	private interface Rota {
		Resposta executar(Massa massa);
	}

	private void assertExclui(Class<?> campo, Rota rota) throws Exception {
		Company nova = cenario.instituicao("Nova " + System.nanoTime());
		User chefe = cenario.membro("chefe@" + nova.getId(), nova, AccessLevels.COMPANY_ADMIN);
		cenario.em(cenario.dominio(nova, "nova" + nova.getId())).como(chefe);
		Long arquivo = enviado("ata.pdf");
		Massa massa = new Massa(cenario, nova, chefe).com(campo.getSimpleName() + ".fileLink", this.link(arquivo));
		massa.um(campo);
		assertEquals(200, baixar(arquivo));
		Resposta resposta = rota.executar(massa);
		assertTrue(resposta.toString(), resposta.sucesso());
		assertEquals(404, baixar(arquivo));
	}

	@Test
	public void todaRotaDeItemDePoliticaExcluiOAnexo() throws Exception {
		assertExclui(FieldItem.class, massa -> cenario.executar(ItemController.class, "deleteItem", massa.um(Item.class).getId()));
		assertExclui(FieldItem.class, massa -> cenario.executar(PolicyController.class, "deletePolicy", massa.um(Policy.class).getId()));
		assertExclui(FieldSubItem.class, massa -> cenario.executar(ItemController.class, "deleteItem", massa.um(Item.class).getId()));
		assertExclui(FieldSubItem.class, massa -> cenario.executar(PolicyController.class, "deletePolicy", massa.um(Policy.class).getId()));
		assertExclui(FieldSubItem.class, massa -> cenario.executar(ItemController.class, "deleteSubitem", massa.um(SubItem.class).getId()));
		assertExclui(FieldSubItem.class, massa -> {
			SubItem pedido = new SubItem();
			pedido.setId(massa.um(SubItem.class).getId());
			pedido.setName("Subitem");
			pedido.setFieldSubItem(new ArrayList<>());
			return cenario.executar(ItemController.class, "updateSubitem", pedido);
		});
	}

	@Test
	public void todaRotaDeItemDePlanoDeRiscoExcluiOAnexo() throws Exception {
		for (Class<?> campo : Arrays.asList(PlanRiskItemField.class, PlanRiskSubItemField.class)) {
			assertExclui(campo, massa -> cenario.executar(PlanRiskItemController.class, "deletePlanRiskItem", massa.um(PlanRiskItem.class).getId()));
			assertExclui(campo, massa -> cenario.executar(PlanRiskController.class, "deletePlanRisk", massa.um(PlanRisk.class).getId()));
		}
		assertExclui(PlanRiskSubItemField.class, massa -> cenario.executar(PlanRiskItemController.class, "deletePlanRiskSubItem", massa.um(PlanRiskSubItem.class).getId()));
		assertExclui(PlanRiskItemField.class, massa -> {
			PlanRiskItem pedido = new PlanRiskItem();
			pedido.setId(massa.um(PlanRiskItem.class).getId());
			pedido.setName("Item");
			pedido.setPlanRiskItemField(new ArrayList<>());
			return cenario.executar(PlanRiskItemController.class, "updatePlanRiskItem", pedido);
		});
		assertExclui(PlanRiskSubItemField.class, massa -> {
			PlanRiskSubItem pedido = new PlanRiskSubItem();
			pedido.setId(massa.um(PlanRiskSubItem.class).getId());
			pedido.setName("Subitem");
			pedido.setPlanRiskSubItemField(new ArrayList<>());
			return cenario.executar(PlanRiskItemController.class, "updatePlanRiskSubItem", pedido);
		});
	}

	@Test
	public void excluirAUnidadeExcluiOsAnexosDosProcessosDela() throws Exception {
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Unit unidade = new Massa(cenario, a, chefe).um(Unit.class);
		cenario.em(dominioA).como(chefe);
		Long arquivo = enviado("processo.pdf");
		assertTrue(cenario.executar(ProcessController.class, "saveProcess", processo(null, unidade, arquivo)).sucesso());
		assertEquals(200, baixar(arquivo));
		assertTrue(cenario.executar(UnitController.class, "deleteUnit", unidade.getId()).sucesso());
		assertEquals(404, baixar(arquivo));
	}
}
