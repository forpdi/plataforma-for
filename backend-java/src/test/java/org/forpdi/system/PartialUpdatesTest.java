package org.forpdi.system;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.plan.Plan;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.hibernate.Session;
import org.junit.Rule;
import org.junit.Test;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;

public class PartialUpdatesTest {

	@Rule
	public Cenario cenario = new Cenario();

	@Test
	public void editarNaoDesfazAExclusaoFeitaPorOutraPessoa() {
		Company a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		Long id = new Massa(cenario, a, gerente).um(Plan.class).getId();
		cenario.em(cenario.dominio(a, "a.edu.br")).como(gerente);
		HibernateDAO dao = cenario.dao();
		Plan lido = dao.exists(id, Plan.class);
		try (Session outra = cenario.factory().openSession()) {
			outra.beginTransaction();
			outra.get(Plan.class, id).setDeleted(true);
			outra.getTransaction().commit();
		}
		lido.setName("Nome novo");
		dao.persist(lido);

		cenario.novaRequisicao();
		Plan gravado = cenario.dao().exists(id, Plan.class);
		assertEquals("Nome novo", gravado.getName());
		assertTrue("Continua excluído", gravado.isDeleted());
	}
}
