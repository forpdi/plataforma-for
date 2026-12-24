package org.forpdi.system;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;

import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.event.Current;
import org.forpdi.core.user.auth.UserSession;
import org.hibernate.Criteria;
import org.hibernate.criterion.Restrictions;
import org.hibernate.internal.CriteriaImpl;

import br.com.caelum.vraptor.boilerplate.HibernateBusiness;

@RequestScoped
public class CriteriaCompanyFilter extends HibernateBusiness{
	
	@Inject
	@Current
	private CompanyDomain domain;
	
	@Inject
	private UserSession session;
	
	/**
	 * Quem não está autenticado só vê planos em vigor, qualquer que seja a consulta. Procura o
	 * plano macro e o plano de metas pelos aliases usados até a instituição.
	 */
	private void restrictToCurrentPlans(Criteria criteria, String companyPath) {
		if (!(criteria instanceof CriteriaImpl) || !companyPath.endsWith(".company") || this.session.isLogged()) {
			return;
		}
		String macro = companyPath.substring(0, companyPath.length() - ".company".length());
		String path = null;
		for (Iterator<?> aliases = ((CriteriaImpl) criteria).iterateSubcriteria(); aliases.hasNext();) {
			CriteriaImpl.Subcriteria alias = (CriteriaImpl.Subcriteria) aliases.next();
			if (macro.equals(alias.getAlias())) {
				path = alias.getPath();
			}
		}
		if (path != null && path.endsWith(".parent")) {
			String plan = path.substring(0, path.length() - ".parent".length());
			for (String owner : new String[] { macro, plan }) {
				criteria.add(Restrictions.eq(owner + ".archived", false)).add(Restrictions.eq(owner + ".deleted", false));
			}
		}
	}
	
	public <E extends Serializable> List<E> filterAndList(Criteria criteria, Class<E> clazz){
		if(domain == null)
			return new ArrayList<E>();
		
		criteria.add(Restrictions.eq("company", domain.getCompany()));
		return this.dao.findByCriteria(criteria, clazz);
	}
	
	public <E extends Serializable> List<E> filterAndList(Criteria criteria, Class<E> clazz, String alias){
		if(domain == null)
			return new ArrayList<E>();
		
		criteria.add(Restrictions.eq(alias, domain.getCompany()));
		this.restrictToCurrentPlans(criteria, alias);
		return this.dao.findByCriteria(criteria, clazz);
	}
	
	public <E extends Serializable> E filterAndFind(Criteria criteria){
		if(domain == null)
			return null;
		
		criteria.add(Restrictions.eq("company", domain.getCompany()));
		return (E) criteria.uniqueResult();
	}
	
	public <E extends Serializable> E filterAndFind(Criteria criteria, String alias){
		if(domain == null)
			return null;
		criteria.add(Restrictions.eq(alias, domain.getCompany()));
		this.restrictToCurrentPlans(criteria, alias);
		return (E) criteria.uniqueResult();
	}

}
