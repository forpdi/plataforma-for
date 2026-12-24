package org.forpdi.planning.attribute.types;

import static org.junit.Assert.assertEquals;

import java.util.Collections;
import java.util.List;

import org.forpdi.core.company.Company;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.utils.BrazilianDate;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.planning.document.DocumentBS;
import org.forpdi.planning.structure.StructureBS;
import org.forpdi.testes.Cenario;
import org.forpdi.testes.Massa;
import org.junit.Rule;
import org.junit.Test;

public class DateFieldTest {

	private static final String[] DATAS = { "31/01/2026", "30/01/2028", "31/03/2026", "31/05/2026", "31/08/2026",
			"31/10/2026", "31/12/2026", "29/02/2028", "01/01/2026" };

	@Rule
	public Cenario cenario = new Cenario();

	@Test
	public void dataDoPlanoNaoMudaAoSalvar() {
		Attribute atributo = new Attribute();
		atributo.setType(DateField.class.getCanonicalName());
		for (String data : DATAS) {
			assertEquals(data, BrazilianDate.format(cenario.executarBS(StructureBS.class)
					.valueStringToValueType(atributo, data).getValueAsDate()));
		}
	}

	@Test
	public void dataDoDocumentoNaoMudaAoSalvar() {
		Company a = cenario.instituicao("A");
		User ana = cenario.membro("ana@a.edu.br", a, AccessLevels.MANAGER);
		DocumentAttribute gravado = new Massa(cenario, a, ana)
				.com("DocumentAttribute.type", DateField.class.getCanonicalName()).um(DocumentAttribute.class);
		cenario.em(cenario.dominio(a, "a.edu.br")).como(ana);
		for (String data : DATAS) {
			DocumentAttribute enviado = new DocumentAttribute();
			enviado.setId(gravado.getId());
			enviado.setValue(data);
			List<DocumentAttribute> salvos = cenario.executarBS(DocumentBS.class)
					.saveAttributes(Collections.singletonList(enviado));
			assertEquals(data, BrazilianDate.format(salvos.get(0).getValueAsDate()));
		}
	}
}
