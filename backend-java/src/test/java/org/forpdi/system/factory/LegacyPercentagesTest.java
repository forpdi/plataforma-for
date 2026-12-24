package org.forpdi.system.factory;

import static org.junit.Assert.assertEquals;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.AttributeInstance;
import org.forpdi.planning.attribute.types.Percentage;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Rule;
import org.junit.Test;

public class LegacyPercentagesTest {

	@Rule
	public Cenario cenario = new Cenario();

	@Test
	public void converteUmaSoVez() {
		Company a = cenario.instituicao("A");
		User gerente = cenario.membro("gerente@a.edu.br", a, AccessLevels.MANAGER);
		Massa massa = new Massa(cenario, a, gerente).com("Attribute.type", Percentage.class.getCanonicalName())
				.com("AttributeInstance.value", "5%").com("AttributeInstance.valueAsNumber", 0.05);
		Long antiga = massa.um(AttributeInstance.class).getId();
		for (int vez = 0; vez < 2; vez++) {
			cenario.novaRequisicao();
			new LegacyPercentages(cenario.dao()).upgrade();
			cenario.novaRequisicao();
			assertEquals(5, cenario.dao().exists(antiga, AttributeInstance.class).getValueAsNumber(), 0.0001);
		}
	}
}
