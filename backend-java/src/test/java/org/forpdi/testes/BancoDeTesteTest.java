package org.forpdi.testes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.forpdi.core.company.Company;
import org.hibernate.metadata.ClassMetadata;
import org.junit.Rule;
import org.junit.Test;

public class BancoDeTesteTest {

	@Rule
	public BancoDeTeste banco = new BancoDeTeste();

	@Test
	public void todasAsEntidadesMapeadasTemTabela() {
		for (ClassMetadata metadados : banco.entidades()) {
			String entidade = metadados.getEntityName();
			banco.sessionManager().getSession().createCriteria(entidade).setMaxResults(1).list();
		}
	}

	@Test
	public void criaOSchemaEPersisteComOsMapeamentosReais() {
		Company company = new Company();
		company.setName("Universidade A");
		company.setLogo("logo.png");
		banco.salvar(company);
		assertNotNull(company.getId());

		banco.novaRequisicao();
		assertEquals("Universidade A", banco.dao().exists(company.getId(), Company.class).getName());
	}
}
