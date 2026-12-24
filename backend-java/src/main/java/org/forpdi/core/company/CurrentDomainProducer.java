package org.forpdi.core.company;

import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;

import org.forpdi.core.event.Current;

/**
 * 
 * @author Renato R. R. de Oliveira
 *
 */
@RequestScoped
public class CurrentDomainProducer {

	@Inject private CompanyBS bs;
	private CompanyDomain domain;
	
	@Produces
	@Current
	public CompanyDomain getInstance() {
		if (domain == null) {
			domain = bs.currentDomain();
		}
		return domain;
	}
}
