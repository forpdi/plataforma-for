package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Date;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import org.forrisco.core.item.FieldItem;
import org.forpdi.core.company.CompanyDomain;
import org.forrisco.risk.Monitor;
import org.forrisco.risk.Risk;
import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.utils.BrazilianDate;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.Currency;
import org.forpdi.planning.attribute.types.Percentage;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.planning.attribute.types.TextArea;
import org.forpdi.planning.attribute.types.enums.FormatValue;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.StructureBS;
import org.forpdi.planning.structure.StructureLevel;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forrisco.core.item.FieldSubItem;
import org.forrisco.core.item.Item;
import org.forrisco.core.item.PlanRiskItem;
import org.forrisco.core.item.PlanRiskSubItem;
import org.forrisco.core.item.PlanRiskSubItemField;
import org.forrisco.core.item.SubItem;
import org.forrisco.core.plan.PlanRisk;
import org.forrisco.core.policy.Policy;
import org.forrisco.core.process.ProcessUnit;
import org.forrisco.core.unit.Unit;
import org.forrisco.risk.RiskLevel;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.itextpdf.text.Document;
import com.itextpdf.text.pdf.PdfDictionary;
import com.itextpdf.text.pdf.PdfName;
import com.itextpdf.text.pdf.PdfObject;
import com.itextpdf.text.pdf.PdfPTable;
import com.itextpdf.text.pdf.PdfReader;
import com.itextpdf.text.pdf.PdfWriter;
import com.itextpdf.text.pdf.parser.PdfTextExtractor;

public class PDFgenerateTest {

	@Rule
	public Cenario cenario = new Cenario();
	@Rule
	public TemporaryFolder pasta = new TemporaryFolder();

	@After
	public void limpar() {
		System.clearProperty("store.pdfs");
	}

	@Test
	public void cadaExportacaoUsaUmaPastaPropriaQueEhApagadaNoFim() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		PDFgenerate primeira = cenario.executarBS(PDFgenerate.class);
		PDFgenerate segunda = cenario.executarBS(PDFgenerate.class);
		File daPrimeira = primeira.workspace();
		assertEquals(pasta.getRoot(), daPrimeira.getParentFile());
		assertEquals("A mesma exportação reaproveita a pasta", daPrimeira, primeira.workspace());
		assertNotEquals(daPrimeira, segunda.workspace());

		Files.write(new File(daPrimeira, "parcial.pdf").toPath(), new byte[] { 1 });
		primeira.cleanWorkspace();
		assertFalse(daPrimeira.exists());
		assertTrue("Não apaga a de outra requisição", segunda.workspace().exists());
	}

	private static String texto(File pdf) throws IOException {
		PdfReader leitor = new PdfReader(pdf.getPath());
		StringBuilder texto = new StringBuilder();
		for (int pagina = 1; pagina <= leitor.getNumberOfPages(); pagina++) {
			texto.append(PdfTextExtractor.getTextFromPage(leitor, pagina)).append('\n');
		}
		assertFontes(leitor);
		leitor.close();
		return texto.toString();
	}

	/** As fontes padrão do PDF não têm símbolos como ≥, e o iText os apaga sem aviso. */
	private static void assertFontes(PdfReader leitor) {
		for (int i = 0; i < leitor.getXrefSize(); i++) {
			PdfObject objeto = leitor.getPdfObject(i);
			if (objeto != null && objeto.isDictionary() && PdfName.FONT.equals(((PdfDictionary) objeto).getAsName(PdfName.TYPE))) {
				PdfName fonte = ((PdfDictionary) objeto).getAsName(PdfName.BASEFONT);
				assertTrue("Texto sem uma fonte de PdfFonts: " + fonte, fonte.toString().contains("LiberationSerif"));
			}
		}
	}

	@Test
	public void relatorioDaUnidadeAceitaProcessoSemAnexo() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, chefe).com("Process.name", "Matrícula").com("Process.fileLink", "")
				.com("Process.file", null);
		massa.um(ProcessUnit.class);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		String texto = texto(cenario.executarBS(PDFgenerate.class).exportUnitReport("Unidade", "Chefe",
				massa.um(Unit.class).getId().toString(), ""));
		assertTrue(texto, texto.contains("Matrícula"));
		assertFalse("Sem anexo, não há link", texto.contains("(link)"));
	}

	@Test
	public void vigenciaDaPoliticaUsaODiaOMesEOAno() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Policy politica = new Massa(cenario, a, chefe).com("Policy.validityBegin", BrazilianDate.parse("01/02/2026"))
				.com("Policy.validityEnd", BrazilianDate.parse("31/12/2027")).um(Policy.class);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		String texto = texto(cenario.executarBS(PDFgenerate.class).exportPolicyReport(politica.getId(), "Política",
				"Chefe", "0", ""));
		assertTrue(texto, texto.contains("01/02/2026 à 31/12/2027"));
	}

	/** As versões anteriores gravavam na matriz os espaços digitados nos nomes. */
	@Test
	public void matrizDaPoliticaMostraACorDoGrauComEspacosNoNome() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, chefe).com("RiskLevel.level", "Leve ").com("RiskLevel.color", 4).com("Policy.matrix",
				"[0,0]Baixa;[0,1] Leve;[0,2]Grave;[1,0]Alta;[1,1]Grave;[1,2]Grave;[2,1]Pequeno;[2,2]Grande");
		massa.um(RiskLevel.class);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		File pdf = cenario.executarBS(PDFgenerate.class).exportPolicyReport(massa.um(Policy.class).getId(), "Política", "Chefe", "0", "");
		PdfReader leitor = new PdfReader(pdf.getPath());
		StringBuilder desenho = new StringBuilder();
		for (int pagina = 1; pagina <= leitor.getNumberOfPages(); pagina++) {
			desenho.append(new String(leitor.getPageContent(pagina), StandardCharsets.ISO_8859_1));
		}
		assertTrue("O verde do grau", desenho.toString().contains("0 0.8 0 rg"));
	}

	/** O segundo item tem o próprio número. O subitem sem texto nem link não aparece. */
	private static void assertTitulos(String texto) {
		for (String titulo : new String[] { "1.1. Escopo", "1.2. Prazos", "2.1. Riscos" }) {
			assertEquals(titulo + ", no sumário e uma vez no texto: " + texto, 3, texto.split(Pattern.quote(titulo), -1).length);
		}
	}

	@Test
	public void relatorioDoPlanoDeRiscoMostraOTituloDeCadaSubitem() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, chefe);
		PlanRiskItem primeiro = cenario.salvar(massa.novo(PlanRiskItem.class));
		PlanRiskItem segundo = cenario.salvar(massa.novo(PlanRiskItem.class));
		StringBuilder subitens = new StringBuilder();
		for (String nome : new String[] { "Escopo", "Prazos", "Riscos" }) {
			PlanRiskSubItem subitem = massa.novo(PlanRiskSubItem.class);
			subitem.setName(nome);
			subitem.setPlanRiskItem("Riscos".equals(nome) ? segundo : primeiro);
			subitens.append(cenario.salvar(subitem).getId()).append(',');
			for (boolean texto : new boolean[] { true, false }) {
				PlanRiskSubItemField campo = massa.novo(PlanRiskSubItemField.class);
				campo.setPlanRiskSubItem(subitem);
				campo.setText(texto);
				campo.setDescription("conteúdo");
				campo.setFileLink("/plataforma-for/api/file/1");
				cenario.salvar(campo);
			}
		}
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		assertTitulos(texto(cenario.executarBS(PDFgenerate.class).exportPlanRiskReport("Plano", "Chefe",
				massa.um(PlanRisk.class).getId(), primeiro.getId() + "," + segundo.getId(), subitens.toString())));
	}

	@Test
	public void relatorioDaPoliticaMostraOTituloDeCadaSubitemUmaVez() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, chefe);
		Item primeiro = cenario.salvar(massa.novo(Item.class));
		Item segundo = cenario.salvar(massa.novo(Item.class));
		StringBuilder subitens = new StringBuilder();
		for (String nome : new String[] { "Escopo", "Prazos", "Vazio", "Riscos" }) {
			SubItem subitem = massa.novo(SubItem.class);
			subitem.setName(nome);
			subitem.setItem("Riscos".equals(nome) ? segundo : primeiro);
			subitens.append(cenario.salvar(subitem).getId()).append(',');
			for (int i = 0; i < 2; i++) {
				FieldSubItem campo = massa.novo(FieldSubItem.class);
				campo.setSubitem(subitem);
				campo.setText(!"Prazos".equals(nome)); // só com links
				campo.setDescription("Vazio".equals(nome) ? "" : "conteúdo");
				campo.setFileLink("/plataforma-for/api/file/1");
				cenario.salvar(campo);
			}
		}
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		String texto = texto(cenario.executarBS(PDFgenerate.class).exportPolicyReport(massa.um(Policy.class).getId(), "Política",
				"Chefe", primeiro.getId() + "," + segundo.getId(), subitens.toString()));
		assertTitulos(texto);
		assertFalse(texto, texto.contains("Vazio"));
	}

	private StructureLevelInstance nivel(Massa massa, StructureLevelInstance pai, Consumer<StructureLevel> tipo) {
		StructureLevel nivel = massa.novo(StructureLevel.class);
		tipo.accept(nivel);
		StructureLevelInstance instancia = massa.novo(StructureLevelInstance.class);
		instancia.setLevel(cenario.salvar(nivel));
		instancia.setParent(pai == null ? null : pai.getId());
		return cenario.salvar(instancia);
	}

	/** O texto gravado tem vírgula, ponto ou símbolo, conforme a tela em que foi digitado. */
	@Test
	public void planoDeMetasMostraMoedaEPorcentagem() throws Exception {
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, chefe);
		StructureLevelInstance eixo = nivel(massa, null, nivel -> { });
		StructureLevelInstance objetivo = nivel(massa, eixo, nivel -> nivel.setObjective(true));
		StructureLevelInstance indicador = nivel(massa, objetivo, nivel -> nivel.setIndicator(true));
		StructureLevelInstance meta = nivel(massa, indicador, nivel -> nivel.setGoal(true));
		StructureBS bs = cenario.executarBS(StructureBS.class);
		for (boolean esperado : new boolean[] { true, false }) {
			Attribute campo = massa.novo(Attribute.class);
			campo.setLevel(meta.getLevel());
			campo.setType((esperado ? Currency.class : Percentage.class).getCanonicalName());
			campo.setExpectedField(esperado);
			campo.setReachedField(!esperado);
			cenario.salvar(campo);
			AttributeInstance valor = bs.valueStringToValueType(campo, esperado ? "1.234,56" : "7,5");
			valor.setAttribute(campo);
			valor.setLevelInstance(meta);
			cenario.salvar(valor);
		}
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		String texto = planoDeMetas(massa);
		assertTrue(texto, texto.contains(FormatValue.NUMERIC.format("1234.56")));
		assertTrue(texto, texto.contains(FormatValue.NUMERIC.format("7.5")));
	}

	private String planoDeMetas(Massa massa) throws Exception {
		File pdf = pasta.newFile("plano.pdf");
		Document documento = new Document();
		PdfWriter.getInstance(documento, Files.newOutputStream(pdf.toPath()));
		documento.open();
		for (PdfPTable tabela : cenario.executarBS(PDFgenerate.class).generatePDFplanTable(massa.um(Plan.class))) {
			documento.add(tabela);
		}
		documento.close();
		return texto(pdf);
	}

	/** Os campos eram procurados pelos ids 7 e 14, que só existiam na primeira estrutura importada. */
	@Test
	public void planoDeMetasMostraOCalculoEOResponsavelDeCadaIndicador() throws Exception {
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		chefe.setName("Ana");
		cenario.salvar(chefe);
		Massa massa = new Massa(cenario, a, chefe);
		StructureLevelInstance objetivo = nivel(massa, nivel(massa, null, nivel -> { }), nivel -> nivel.setObjective(true));
		StructureLevelInstance completo = nivel(massa, objetivo, nivel -> nivel.setIndicator(true));
		Attribute calculo = campo(massa, completo.getLevel(), "Descrição do cálculo", TextArea.class);
		Attribute responsavel = campo(massa, completo.getLevel(), "Responsável", ResponsibleField.class);
		valor(massa, calculo, completo, "soma");
		valor(massa, responsavel, completo, chefe.getId().toString());
		StructureLevelInstance vazio = massa.novo(StructureLevelInstance.class);
		vazio.setName("Indicador vazio");
		vazio.setLevel(completo.getLevel());
		vazio.setParent(objetivo.getId());
		cenario.salvar(vazio);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		String texto = planoDeMetas(massa).replaceAll("\\s+", " ");
		for (String trecho : new String[] { "Cálculo: soma", "Responsável: Ana", "Cálculo: - Responsável: -" }) {
			assertTrue(trecho + " em " + texto, texto.contains(trecho));
		}
	}

	private Attribute campo(Massa massa, StructureLevel nivel, String rotulo, Class<?> tipo) {
		Attribute campo = massa.novo(Attribute.class);
		campo.setLevel(nivel);
		campo.setLabel(rotulo);
		campo.setType(tipo.getCanonicalName());
		return cenario.salvar(campo);
	}

	private void valor(Massa massa, Attribute campo, StructureLevelInstance nivel, String texto) {
		AttributeInstance valor = massa.novo(AttributeInstance.class);
		valor.setAttribute(campo);
		valor.setLevelInstance(nivel);
		valor.setValue(texto);
		cenario.salvar(valor);
	}

	/** Cada seção do relatório do painel lista só os riscos que o nome dela diz, como o gráfico da tela. */
	@Test
	public void relatorioDoPainelSeparaOsRiscosPorPrazoETipo() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, chefe).com("RiskLevel.level", "Grave").com("Risk.periodicity", "Mensal")
				.com("Risk.begin", new Date(0));
		RiskLevel grau = massa.um(RiskLevel.class);
		Object[][] riscos = { { "Monitorado", "Ameaça", 0 }, { "Quase", "Ameaça", 29 }, { "Vencido", "Oportunidade", 40 },
				{ "Esquecido", "Oportunidade", null } };
		for (Object[] dados : riscos) {
			Risk risco = massa.novo(Risk.class);
			risco.setName((String) dados[0]);
			risco.setType((String) dados[1]);
			risco.setRiskLevel(grau);
			cenario.salvar(risco);
			if (dados[2] != null) {
				Monitor monitoramento = massa.novo(Monitor.class);
				monitoramento.setRisk(risco);
				monitoramento.setBegin(new Date(System.currentTimeMillis() - (Integer) dados[2] * 24L * 60 * 60 * 1000));
				cenario.salvar(monitoramento);
			}
		}
		CompanyDomain dominio = cenario.dominio(a, "a.edu.br");
		String[][] secoes = { { "Riscos em dia", "Monitorado" }, { "Riscos próximos a vencer", "Quase" },
				{ "Riscos atrasados", "Vencido", "Esquecido" }, { "Riscos não iniciados", "Esquecido" },
				{ "Riscos - Grave Ameaças", "Monitorado", "Quase" }, { "Riscos - Grave Oportunidades", "Vencido", "Esquecido" } };
		for (String[] secao : secoes) {
			cenario.em(dominio).como(chefe);
			String texto = texto(cenario.executarBS(PDFgenerate.class).exportBoardReport("Painel", "Chefe",
					massa.um(PlanRisk.class).getId(), secao[0]));
			for (Object[] dados : riscos) {
				assertEquals(secao[0] + ": " + dados[0], Arrays.asList(secao).contains(dados[0]), texto.contains((String) dados[0]));
			}
		}
	}

	/** A fonte padrão dos PDFs apagava estes símbolos sem aviso: "≥ 10" virava "10". */
	@Test
	public void simbolosForaDoLatin1Aparecem() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, chefe).com("FieldItem.isText", true).com("FieldItem.name", "Média ≥ 7 → aprovação")
				.com("FieldItem.description", "<p>Σ notas ≤ <strong>10 ≠ 0</strong> ✓ ou ✗ fim</p>");
		massa.um(FieldItem.class);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		Long item = massa.um(Item.class).getId();
		String texto = texto(cenario.executarBS(PDFgenerate.class).exportPolicyReport(massa.um(Policy.class).getId(), "Política ≥ 1",
				"Chefe", item.toString(), ""));
		for (String trecho : new String[] { "Política ≥ 1", "Média ≥ 7 → aprovação", "Σ notas ≤ 10 ≠ 0", "0 " + (char) 0x25A1 + " ou " + (char) 0x25A1 + " fim" }) {
			assertTrue(trecho + " em " + texto, texto.contains(trecho));
		}
	}

	@Test
	public void simbolosAparecemNosRelatoriosDoForRisco() throws Exception {
		System.setProperty("store.pdfs", pasta.getRoot().getPath());
		Company a = cenario.instituicao("A");
		User chefe = cenario.membro("chefe@a.edu.br", a, AccessLevels.COMPANY_ADMIN);
		Massa massa = new Massa(cenario, a, chefe).com("Policy.name", "Política ≥ 1").com("Policy.description", "Meta ≥ 2 →")
				.com("PlanRisk.description", "Plano ≥ 3 →").com("Process.name", "Processo ≥ 4").com("Process.objective", "Objetivo ≥ 5")
				.com("Process.fileLink", "").com("Process.file", null).com("Item.name", "Item ≥ 6").com("FieldItem.isText", false)
				.com("FieldItem.description", "Anexo ≥ 7").com("FieldItem.fileLink", "/plataforma-for/api/file/1");
		massa.um(ProcessUnit.class);
		massa.um(FieldItem.class);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(chefe);
		PDFgenerate pdf = cenario.executarBS(PDFgenerate.class);
		assertContem(texto(pdf.exportPolicyReport(massa.um(Policy.class).getId(), "Política", "Chefe", "0," + massa.um(Item.class).getId(), "")),
				"Meta ≥ 2 →", "Item ≥ 6", "Anexo ≥ 7");
		assertContem(texto(pdf.exportPlanRiskReport("Plano", "Chefe", massa.um(PlanRisk.class).getId(), "0", "")), "Plano ≥ 3 →", "Política ≥ 1");
		assertContem(texto(pdf.exportUnitReport("Unidade", "Chefe", massa.um(Unit.class).getId().toString(), "")), "Processo ≥ 4", "Objetivo ≥ 5");
	}

	private static void assertContem(String texto, String... trechos) {
		for (String trecho : trechos) {
			assertTrue(trecho + " em " + texto, texto.contains(trecho));
		}
	}
}
