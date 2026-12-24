package org.forpdi.core.tenancy;

import java.io.Serializable;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Specializes;
import jakarta.inject.Inject;

import org.forpdi.core.abstractions.BusinessRuleException;
import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.company.CurrentDomainProducer;
import org.forpdi.core.user.User;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.planning.attribute.Attribute;
import org.forpdi.planning.document.DocumentAttribute;
import org.forpdi.planning.structure.StructureLevelInstance;
import org.hibernate.LockOptions;
import org.hibernate.FlushMode;
import org.hibernate.Hibernate;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.criterion.Projections;
import org.hibernate.criterion.Restrictions;
import org.hibernate.engine.spi.EntityEntry;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.engine.spi.Status;
import org.hibernate.metadata.ClassMetadata;
import org.hibernate.proxy.HibernateProxy;
import org.hibernate.type.Type;
import org.jboss.logging.Logger;

import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.SimpleLogicalDeletableEntity;
import br.com.caelum.vraptor.boilerplate.factory.SessionManager;

/**
 * DAO usado nas requisições, restrito à instituição do domínio acessado:
 * <ul>
 * <li>{@link #exists} devolve null para registros de outra instituição;</li>
 * <li>as consultas falham se carregarem um registro alheio ({@link TenantLoadListener});</li>
 * <li>as gravações, inclusive em cascata, falham se o registro, ou algum que ele referencie, for alheio
 * ({@link TenantWriteListener}).</li>
 * </ul>
 * As tarefas agendadas criam o próprio {@link HibernateDAO} e não passam por aqui.
 */
@Specializes
@RequestScoped
public class TenantAwareDAO extends HibernateDAO {

	private static final Logger LOG = Logger.getLogger(TenantAwareDAO.class);
	private static final String ATTRIBUTE_OWNER = "select structure.company.id from " + Attribute.class.getName()
			+ " attribute join attribute.level level join level.structure structure where attribute.id = :id";
	private static final String DOCUMENT_ATTRIBUTE_OWNER = "select macro.company.id from "
			+ DocumentAttribute.class.getName() + " attribute join attribute.section section"
			+ " join section.document document join document.plan macro where attribute.id = :id";
	private static final Set<String> WRITE_METHODS = new HashSet<String>(
			Arrays.asList("persist", "save", "update", "saveOrUpdate", "merge", "replicate", "delete"));
	private static final ThreadLocal<TenantAwareDAO> CURRENT = new ThreadLocal<TenantAwareDAO>();

	@Inject private CurrentDomainProducer domains;

	private boolean joined = false;
	private boolean resolving = false;
	private boolean resolved = false;
	private Long companyId;
	private final Set<Long> knownMembers = new HashSet<Long>();
	private final Map<String, Long> attributeOwners = new HashMap<String, Long>();
	/** Registros da instituição atual lidos ou incluídos nesta requisição. */
	private final Set<Object> verified = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
	/** Os que foram incluídos. O dono deles pode ser só o id que veio no JSON, sem a instituição. */
	private final Set<Object> created = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());

	@Deprecated
	protected TenantAwareDAO() {
		this(null);
	}

	@Inject
	public TenantAwareDAO(SessionManager sessionManager) {
		super(sessionManager);
	}

	static TenantAwareDAO current() {
		return CURRENT.get();
	}

	/** Desvincula o DAO da thread ao fim da requisição. */
	@PreDestroy
	public void release() {
		if (CURRENT.get() == this) {
			CURRENT.remove();
		}
	}

	@Override
	protected Session getSession() {
		CURRENT.set(this);
		if (!this.resolved && !this.resolving) {
			this.resolving = true;
			try {
				CompanyDomain domain = this.domains.getInstance();
				this.companyId = domain == null ? null : domain.getCompany().getId();
				this.resolved = true;
			} finally {
				this.resolving = false;
			}
		}
		return super.getSession();
	}

	// ---------------------------------------------------------------- leitura

	@Override
	public <E extends Serializable> E exists(Serializable id, Class<E> clazz) {
		if (id == null) {
			return null;
		}
		try {
			E entity = super.exists(id, clazz);
			if (entity == null || this.isAccessible(entity)) {
				return entity;
			}
			LOG.warnf("Acesso negado a %s %s, de outra instituição.", clazz.getSimpleName(), id);
			this.getSession().evict(entity);
		} catch (TenantViolationException ex) {
			if (this.getSession().getTransaction().isActive()) {
				throw ex; // não dá para continuar a transação depois de um erro no carregamento
			}
			// O registro ou algum dono dele é de outra instituição. A sessão do Hibernate fica
			// inconsistente depois de um erro no carregamento e precisa ser descartada.
			LOG.warnf("Acesso negado a %s %s: %s", clazz.getSimpleName(), id, ex.getMessage());
			this.closeSession();
		}
		return null;
	}

	private boolean isAccessible(Object entity) {
		if (this.resolving || !TenantOwnership.isOwned(Hibernate.getClass(entity))) {
			return true;
		}
		Long owner = TenantOwnership.companyOf(entity, this::companyOfAttribute);
		return owner == null || owner.equals(this.companyId);
	}

	void checkLoaded(Object entity) {
		if (this.resolving || !TenantOwnership.isOwned(Hibernate.getClass(entity))) {
			return;
		}
		Long owner = TenantOwnership.companyOf(entity, this::companyOfAttribute);
		if (owner != null && !owner.equals(this.companyId)) {
			throw new TenantViolationException(
					"Consulta carregou " + Hibernate.getClass(entity).getSimpleName() + " de outra instituição.");
		}
		this.verified.add(entity);
	}

	/**
	 * Consulta em uma sessão à parte, na mesma conexão: este método também é chamado
	 * enquanto a sessão principal carrega registros.
	 */
	private Long companyOfAttribute(boolean document, Long attributeId) {
		if (attributeId == null) {
			return null;
		}
		String key = document + ":" + attributeId;
		Long owner = this.attributeOwners.get(key);
		if (owner == null) {
			SessionFactory factory = super.getSession().getSessionFactory();
			owner = super.getSession().doReturningWork(connection -> (Long) factory.openStatelessSession(connection)
					.createQuery(document ? DOCUMENT_ATTRIBUTE_OWNER : ATTRIBUTE_OWNER).setLong("id", attributeId)
					.uniqueResult());
			if (owner != null) {
				this.attributeOwners.put(key, owner);
			}
		}
		return owner;
	}

	private Object find(Class<?> type, Long id) {
		return id == null ? null : this.getSession().get(type, id);
	}

	// ---------------------------------------------------------------- escrita

	@Override
	public void persist(Serializable entity) {
		this.write(() -> {
			this.checkWrite(entity);
			if (this.joined) {
				this.getSession().persist(entity);
			} else {
				super.persist(entity);
			}
			return null;
		});
	}

	@Override
	public Serializable save(Serializable entity) {
		return this.write(() -> {
			this.checkWrite(entity);
			return this.joined ? this.getSession().save(entity) : super.save(entity);
		});
	}

	@Override
	public void update(Serializable entity) {
		this.write(() -> {
			this.checkWrite(entity);
			if (this.joined) {
				this.getSession().update(entity);
			} else {
				super.update(entity);
			}
			return null;
		});
	}

	@Override
	public void delete(Serializable entity) {
		this.write(() -> {
			this.checkWrite(entity);
			if (this.joined) {
				this.getSession().delete(entity);
			} else {
				super.delete(entity);
			}
			return null;
		});
	}

	/** A operação recebe uma sessão que confere cada gravação, como os demais métodos deste DAO. */
	@Override
	public void execute(TransactionalOperation operation) {
		this.write(() -> {
			TransactionalOperation checked = session -> {
				operation.execute(this.guarded((SessionImplementor) session));
				this.checkManaged((SessionImplementor) session);
			};
			if (this.joined) {
				checked.execute(this.getSession());
			} else {
				super.execute(checked);
			}
			return null;
		});
	}

	/** Une em uma só transação todas as gravações feitas pela operação. Veja {@link Transactions}. */
	void join(Runnable operation) {
		if (this.joined) {
			operation.run();
			return;
		}
		this.write(() -> {
			super.execute(session -> {
				this.joined = true;
				try {
					operation.run();
				} finally {
					this.joined = false;
				}
			});
			return null;
		});
	}

	/** Bloqueia o registro até o fim da transação e relê os dados, que podem ter mudado durante a espera. */
	void lock(Serializable record) {
		this.getSession().buildLockRequest(LockOptions.UPGRADE).lock(record);
		this.getSession().refresh(record);
		if (record instanceof SimpleLogicalDeletableEntity && ((SimpleLogicalDeletableEntity) record).isDeleted()) {
			throw new BusinessRuleException("Este registro foi excluído por outra pessoa.");
		}
	}

	/** O DAO base só desfaz a transação em falhas de conexão. Aqui, qualquer erro desfaz tudo. */
	private <T> T write(Supplier<T> operation) {
		if (this.joined) {
			return operation.get(); // quem abriu a transação também a desfaz
		}
		try {
			return operation.get();
		} catch (RuntimeException ex) {
			Transaction transaction = this.getSession().getTransaction();
			if (transaction.isActive()) {
				transaction.rollback();
			}
			this.closeSession();
			throw ex;
		}
	}

	/** Indica se a sessão é a desta requisição. */
	boolean uses(Object session) {
		return super.getSession() == session;
	}

	/** Chamado antes de cada INSERT. */
	void checkInsert(SharedSessionContractImplementor source, Object entity) {
		Class<?> type = Hibernate.getClass(entity);
		if (!TenantOwnership.isOwned(type) || this.verified.contains(entity)) {
			return;
		}
		SessionImplementor session = (SessionImplementor) source;
		this.withoutFlush(session, () -> {
			this.checkReferences(session, entity, null);
			this.checkOwner(session, entity, type);
		});
		this.verified.add(entity);
		this.created.add(entity);
	}

	/** Chamado antes de cada UPDATE e DELETE. O registro precisa ter sido lido nesta requisição. */
	void checkChange(SharedSessionContractImplementor source, Object entity) {
		Class<?> type = Hibernate.getClass(entity);
		if (!TenantOwnership.isOwned(type)) {
			return;
		}
		if (!this.verified.contains(entity)) {
			throw this.violation(type, "sem leitura prévia");
		}
		SessionImplementor session = (SessionImplementor) source;
		EntityEntry entry = session.getPersistenceContext().getEntry(entity);
		if (entry != null && entry.getStatus() == Status.MANAGED) {
			this.withoutFlush(session, () -> this.checkReferences(session, entity, entry));
		}
	}

	/** As conferências consultam o banco no meio de uma gravação, que não pode ser reiniciada por elas. */
	private void withoutFlush(SessionImplementor session, Runnable check) {
		FlushMode mode = session.getHibernateFlushMode();
		session.setHibernateFlushMode(FlushMode.MANUAL);
		try {
			check.run();
		} finally {
			session.setHibernateFlushMode(mode);
		}
	}

	private Session guarded(SessionImplementor session) {
		return (Session) Proxy.newProxyInstance(Session.class.getClassLoader(), new Class<?>[] { Session.class },
				(proxy, method, args) -> {
					if (WRITE_METHODS.contains(method.getName())) {
						Object entity = args[args[0] instanceof String ? 1 : 0];
						this.checkOwnership(session, (Serializable) entity);
					}
					try {
						return method.invoke(session, args);
					} catch (InvocationTargetException ex) {
						throw ex.getCause();
					}
				});
	}

	/**
	 * Confere a entidade e as demais já carregadas, porque o commit grava todas as
	 * que tiverem sido alteradas na requisição.
	 */
	private void checkWrite(Serializable entity) {
		SessionImplementor session = (SessionImplementor) this.getSession();
		this.checkOwnership(session, entity);
		this.checkManaged(session);
	}

	private void checkManaged(SessionImplementor session) {
		for (Map.Entry<Object, EntityEntry> managed : session.getPersistenceContext().reentrantSafeEntityEntries()) {
			this.checkReferences(session, managed.getKey(), managed.getValue());
		}
	}

	private void checkOwnership(SessionImplementor session, Serializable entity) {
		Class<?> type = Hibernate.getClass(entity);
		if (!TenantOwnership.isOwned(type)) {
			return;
		}
		EntityEntry entry = session.getPersistenceContext().getEntry(entity);
		if (entry == null) {
			this.checkReferences(session, entity, null);
			ClassMetadata metadata = session.getFactory().getClassMetadata(type);
			if (!metadata.getIdentifierType().isComponentType()) {
				Serializable id = metadata.getIdentifier(entity, session);
				if (id != null && this.exists(id, type.asSubclass(Serializable.class)) == null) {
					throw this.violation(type, id);
				}
			}
		}
		this.checkOwner(session, entity, type);
	}

	private void checkOwner(SessionImplementor session, Object entity, Class<?> type) {
		if (this.companyId == null) {
			throw new TenantViolationException("Não há instituição definida para gravar " + type.getSimpleName() + ".");
		}
		Long owner = this.ownerOf(session, entity, type);
		if (!this.companyId.equals(owner)) {
			throw this.violation(type, "novo");
		}
	}

	/**
	 * As associações recebidas no JSON só têm o id preenchido. Depois de conferidas
	 * pelo {@link #checkReferences}, basta uma delas para saber a instituição.
	 */
	private Long ownerOf(SessionImplementor session, Object entity, Class<?> type) {
		Long owner = TenantOwnership.companyOf(entity, this::companyOfAttribute);
		if (owner != null) {
			return owner;
		}
		ClassMetadata metadata = session.getFactory().getClassMetadata(type);
		Type[] types = metadata.getPropertyTypes();
		String[] names = metadata.getPropertyNames();
		for (int i = 0; i < types.length; i++) {
			if (types[i].isEntityType() && TenantOwnership.isOwned(types[i].getReturnedClass())) {
				Serializable id = this.identifierOf(session, metadata.getPropertyValue(entity, names[i]));
				Object loaded = this.find(types[i].getReturnedClass(), (Long) id);
				if (this.created.contains(loaded)) {
					return this.companyId; // conferido na inclusão, como um item e os campos dele
				}
				owner = loaded == null ? null : TenantOwnership.companyOf(loaded, this::companyOfAttribute);
				if (owner != null) {
					return owner;
				}
			}
		}
		return null;
	}

	private void checkReferences(SessionImplementor session, Object entity, EntityEntry entry) {
		Class<?> type = Hibernate.getClass(entity);
		if (!TenantOwnership.isOwned(type)) {
			return;
		}
		ClassMetadata metadata = session.getFactory().getClassMetadata(type);
		Type[] types = metadata.getPropertyTypes();
		String[] names = metadata.getPropertyNames();
		for (int i = 0; i < types.length; i++) {
			if (!types[i].isEntityType()) {
				continue;
			}
			Object value = metadata.getPropertyValue(entity, names[i]);
			Object loaded = this.loadedValue(entry, names[i]);
			if (value == null || value == loaded) {
				continue;
			}
			Serializable id = this.identifierOf(session, value);
			if (id != null && !id.equals(this.identifierOf(session, loaded))) {
				this.checkReference(types[i].getReturnedClass(), id);
			}
		}
		if (entity instanceof StructureLevelInstance) {
			Long parent = ((StructureLevelInstance) entity).getParent();
			if (parent != null && !parent.equals(this.loadedValue(entry, "parent"))) {
				this.checkReference(StructureLevelInstance.class, parent);
			}
		}
	}

	private Object loadedValue(EntityEntry entry, String property) {
		return entry == null || entry.getLoadedState() == null ? null : entry.getLoadedValue(property);
	}

	private Serializable identifierOf(SessionImplementor session, Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof HibernateProxy) {
			return ((HibernateProxy) value).getHibernateLazyInitializer().getIdentifier();
		}
		return session.getFactory().getClassMetadata(value.getClass()).getIdentifier(value, session);
	}

	private void checkReference(Class<?> type, Serializable id) {
		boolean allowed;
		if (type == Company.class) {
			allowed = id.equals(this.companyId);
		} else if (type == User.class) {
			allowed = this.isMember((Long) id) || this.isAlreadyReferenced((Long) id);
		} else {
			allowed = !TenantOwnership.isOwned(type) || this.exists(id, type.asSubclass(Serializable.class)) != null;
		}
		if (!allowed) {
			throw this.violation(type, id);
		}
	}

	/**
	 * Quem saiu da instituição continua nos registros antigos dela, e uma cópia deles mantém
	 * a pessoa. Só vale para usuários citados em registros já lidos ou incluídos na requisição.
	 */
	private boolean isAlreadyReferenced(Long userId) {
		SessionImplementor session = (SessionImplementor) this.getSession();
		for (Object entity : this.verified) {
			ClassMetadata metadata = session.getFactory().getClassMetadata(Hibernate.getClass(entity));
			Type[] types = metadata.getPropertyTypes();
			for (int i = 0; i < types.length; i++) {
				if (types[i].isEntityType() && types[i].getReturnedClass() == User.class && userId.equals(
						this.identifierOf(session, this.originalValue(session, entity, metadata, i)))) {
					return true;
				}
			}
		}
		return false;
	}

	/** O valor lido do banco: o atual pode ter sido trocado pela requisição. */
	private Object originalValue(SessionImplementor session, Object entity, ClassMetadata metadata, int index) {
		EntityEntry entry = session.getPersistenceContext().getEntry(entity);
		return entry == null || entry.getLoadedState() == null ? null : entry.getLoadedState()[index];
	}

	private boolean isMember(Long userId) {
		if (this.knownMembers.contains(userId)) {
			return true;
		}
		User user = this.exists(userId, User.class);
		boolean member = user != null && (user.getAccessLevel() >= AccessLevels.SYSTEM_ADMIN.getLevel()
				|| (Long) this.newCriteria(CompanyUser.class).add(Restrictions.eq("user", user))
						.add(Restrictions.eq("company.id", this.companyId)).setProjection(Projections.rowCount())
						.uniqueResult() > 0);
		if (member) {
			this.knownMembers.add(userId);
		}
		return member;
	}

	private TenantViolationException violation(Class<?> type, Object id) {
		return new TenantViolationException(type.getSimpleName() + " " + id + " não pertence à instituição atual.");
	}
}
