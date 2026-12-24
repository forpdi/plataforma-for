package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.Structure;
import org.forpdi.system.Archive;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forrisco.core.item.FieldItem;
import org.forrisco.core.process.Process;
import org.hibernate.criterion.Restrictions;
import org.hibernate.stat.Statistics;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

public class OwnerlessRecordsTest {

	@Rule
	public Cenario cenario = new Cenario();

	private Company a;
	private Massa daA;
	private Massa daB;

	@Before
	public void preparar() {
		a = cenario.instituicao("A");
		Company b = cenario.instituicao("B");
		daA = new Massa(cenario, a, cenario.membro("a@a.edu.br", a, AccessLevels.MANAGER)).com("Structure.company", null)
				.com("Process.company", null);
		daB = new Massa(cenario, b, cenario.membro("b@b.edu.br", b, AccessLevels.MANAGER));
	}

	private void iniciar() {
		cenario.novaRequisicao();
		OwnerlessRecords registros = new OwnerlessRecords(cenario.dao());
		registros.assignCompanies();
		registros.assignArchives();
		cenario.novaRequisicao();
	}

	@Test
	public void deduzAInstituicaoPelosVinculos() {
		Process processo = daA.um(Process.class);
		Structure estrutura = daA.um(Structure.class);
		daA.um(Plan.class);
		daA.novo(Plan.class);
		iniciar();
		assertEquals(a.getId(), cenario.dao().exists(processo.getId(), Process.class).getCompany().getId());
		assertEquals(a.getId(), cenario.dao().exists(estrutura.getId(), Structure.class).getCompany().getId());
	}

	@Test
	public void estruturaCompartilhadaContinuaSemDono() {
		Structure estrutura = daA.um(Structure.class);
		daA.um(Plan.class);
		daB.com("Plan.structure", estrutura).um(Plan.class);
		iniciar();
		assertNull(cenario.dao().exists(estrutura.getId(), Structure.class).getCompany());
	}

	private Archive anexo() {
		Archive anexo = new Archive();
		anexo.setName("antigo.pdf");
		return cenario.salvar(anexo);
	}

	private static String link(Archive anexo) {
		return "https://a.edu.br/forpdi/api/file/" + anexo.getId();
	}

	private Company dono(Archive anexo) {
		return cenario.dao().exists(anexo.getId(), Archive.class).getCompany();
	}

	@Test
	public void anexoAntigoFicaComAUnicaInstituicaoQueOUtiliza() {
		Archive doProcesso = anexo();
		Archive doCampo = anexo();
		daA.com("Process.file", doProcesso).um(Process.class);
		daA.com("FieldItem.fileLink", link(doCampo)).um(FieldItem.class);
		iniciar();
		assertEquals(a.getId(), dono(doProcesso).getId());
		assertEquals(a.getId(), dono(doCampo).getId());
	}

	@Test
	public void quantidadeDeAnexosNaoAumentaAsTransacoesDaInicializacao() {
		for (int i = 0; i < 20; i++) {
			anexo();
		}
		Statistics estatisticas = cenario.factory().getStatistics();
		estatisticas.setStatisticsEnabled(true);
		cenario.novaRequisicao();
		new OwnerlessRecords(cenario.dao()).assignArchives();
		assertTrue(estatisticas.toString(), estatisticas.getTransactionCount() < 5);
		cenario.novaRequisicao();
		assertEquals(20, cenario.dao().newCriteria(Archive.class).add(Restrictions.eq("ownerSearched", true)).list().size());
	}

	/** O envio de um arquivo com o nome de outro já existente devolvia o registro dele, mesmo de outra instituição. */
	@Test
	public void cadaInstituicaoFicaComOProprioRegistroDoAnexo() {
		Archive disputado = anexo();
		Process deA = daA.com("Process.file", disputado).com("Process.fileLink", link(disputado)).um(Process.class);
		Process deB = daB.com("Process.file", disputado).com("Process.fileLink", link(disputado)).um(Process.class);
		FieldItem campoDeB = daB.com("FieldItem.fileLink", link(disputado)).com("FieldItem.deleted", true).um(FieldItem.class);
		FieldItem semRelacao = daB.com("FieldItem.fileLink", "https://a.edu.br/forpdi/api/file/1" + disputado.getId()).novo(FieldItem.class);
		cenario.salvar(semRelacao);
		iniciar();

		assertEquals("A de menor número fica com o registro original", a.getId(), dono(disputado).getId());
		Archive deAFica = cenario.dao().exists(deA.getId(), Process.class).getFile();
		assertEquals(disputado.getId(), deAFica.getId());
		Process lido = cenario.dao().exists(deB.getId(), Process.class);
		Archive copia = lido.getFile();
		assertNotEquals(disputado.getId(), copia.getId());
		assertEquals(daB.um(Company.class).getId(), copia.getCompany().getId());
		assertEquals("antigo.pdf", copia.getName());
		assertTrue("Não é buscado de novo", copia.getOwnerSearched());
		assertEquals(link(copia), lido.getFileLink());
		assertEquals(link(copia), cenario.dao().exists(campoDeB.getId(), FieldItem.class).getFileLink());
		assertEquals(semRelacao.getFileLink(), cenario.dao().exists(semRelacao.getId(), FieldItem.class).getFileLink());
		iniciar();
		assertEquals("Só na primeira vez", 2, cenario.dao().newCriteria(Archive.class).list().size());
	}

	@Test
	public void vinculoCriadoDepoisDaAtualizacaoNaoDaPosseDoAnexo() {
		Archive semUso = anexo();
		iniciar();
		daB.com("FieldItem.fileLink", link(semUso)).um(FieldItem.class);
		iniciar();
		assertNull(dono(semUso));
	}
}
