package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.plan.Plan;
import org.forpdi.planning.structure.Structure;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.forrisco.core.process.Process;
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
		new OwnerlessRecords(cenario.dao()).assignCompanies();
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
}
