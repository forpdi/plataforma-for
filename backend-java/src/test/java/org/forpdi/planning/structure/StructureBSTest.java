package org.forpdi.planning.structure;

import static org.junit.Assert.assertEquals;

import java.util.Collections;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.ResponsibleField;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

/** Consultas de uma pessoa responsável por níveis em mais de uma instituição. */
public class StructureBSTest {

	@Rule
	public Cenario cenario = new Cenario();

	private User pessoa;
	private StructureLevelInstance daA;

	@Before
	public void preparar() {
		Company a = cenario.instituicao("A");
		Company b = cenario.instituicao("B");
		CompanyDomain dominioA = cenario.dominio(a, "a.edu.br");
		cenario.dominio(b, "b.edu.br");
		pessoa = cenario.membro("pessoa@a.edu.br", a, AccessLevels.COLABORATOR);
		cenario.vincular(pessoa, b, AccessLevels.COLABORATOR);
		daA = indicadorSobResponsabilidade(a);
		indicadorSobResponsabilidade(b);
		cenario.em(dominioA).como(pessoa);
	}

	private StructureLevelInstance indicadorSobResponsabilidade(Company company) {
		Massa massa = new Massa(cenario, company, pessoa).com("StructureLevel.indicator", true)
				.com("Attribute.type", ResponsibleField.class.getCanonicalName())
				.com("AttributeInstance.value", pessoa.getId().toString());
		massa.um(Attribute.class);
		massa.um(AttributeInstance.class);
		return massa.um(StructureLevelInstance.class);
	}

	@Test
	public void indicadoresDaPessoaSaoSoOsDaInstituicaoAtual() {
		StructureBS bs = cenario.executarBS(StructureBS.class);
		br.com.caelum.vraptor.boilerplate.bean.PaginatedList<StructureLevelInstance> lista = bs.listIndicators(null, null,
				null, 1, 10);
		assertEquals(Long.valueOf(1), lista.getTotal());
		assertEquals(daA.getId(), lista.getList().get(0).getId());
	}

	@Test
	public void buscaPorResponsavelSoTrazNiveisDaInstituicaoAtual() {
		StructureBS bs = cenario.executarBS(StructureBS.class);
		assertEquals(1, bs.listLevelInstancesByResponsible(Collections.singletonList(pessoa)).size());
		assertEquals(0, bs.listLevelInstancesByResponsible(Collections.<User>emptyList()).size());
	}
}
