package org.forpdi.testes;

import java.io.ByteArrayOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.spi.CDI;
import jakarta.enterprise.inject.spi.CDIProvider;
import jakarta.inject.Inject;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.forpdi.core.company.Company;
import org.forpdi.core.company.CompanyDomain;
import org.forpdi.core.company.CompanyUser;
import org.forpdi.core.company.CurrentDomainProducer;
import org.forpdi.core.tenancy.TenantAwareDAO;
import org.forpdi.core.tenancy.TenantViolationException;
import org.forpdi.core.user.User;
import org.forpdi.core.event.Current;
import org.forpdi.core.user.auth.LoginState;
import org.forpdi.core.user.auth.UserAccessToken;
import org.forpdi.core.user.authz.AccessLevels;
import org.forpdi.core.user.authz.Permission;
import org.forpdi.core.user.authz.PermissionInterceptor;
import org.forpdi.core.user.authz.UserPermission;
import org.forpdi.system.factory.GsonBrazilianDateConverter;
import org.mockito.Mockito;

import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSerializer;

import br.com.caelum.vraptor.Result;
import br.com.caelum.vraptor.boilerplate.HibernateDAO;
import br.com.caelum.vraptor.boilerplate.factory.SessionManager;
import br.com.caelum.vraptor.controller.ControllerMethod;
import br.com.caelum.vraptor.controller.DefaultControllerMethod;
import br.com.caelum.vraptor.core.DefaultReflectionProvider;
import br.com.caelum.vraptor.core.InterceptorStack;
import br.com.caelum.vraptor.http.Parameter;
import br.com.caelum.vraptor.http.ParanamerNameProvider;
import br.com.caelum.vraptor.interceptor.DefaultTypeNameExtractor;
import br.com.caelum.vraptor.serialization.JSONSerialization;
import br.com.caelum.vraptor.serialization.Serializee;
import br.com.caelum.vraptor.serialization.gson.GsonBuilderWrapper;
import br.com.caelum.vraptor.serialization.gson.GsonJSONSerialization;
import br.com.caelum.vraptor.serialization.gson.GsonSerializerBuilder;
import br.com.caelum.vraptor.view.Results;

/**
 * Executa os controllers reais, com os BS reais, contra o {@link BancoDeTeste},
 * passando antes pelo {@link PermissionInterceptor}. Cada chamada equivale a uma
 * requisição: sessão nova do Hibernate e objetos novos.
 */
public class Cenario extends BancoDeTeste {

	/** O CDI só aceita um provider por JVM; ele delega para o cenário em execução. */
	private static Cenario atual;

	static {
		registrarCDI();
	}

	private final Map<Class<?>, Object> fixos = new HashMap<>();
	private final Map<String, String> cabecalhos = new HashMap<>();
	private final Map<String, String> parametros = new HashMap<>();
	private final Map<String, String> cookies = new HashMap<>();
	private String atributosDoCookie;
	private Map<String, String> cabecalhosDaResposta = new HashMap<>();
	private ByteArrayOutputStream binario = new ByteArrayOutputStream();
	private Map<Class<?>, Object> escopo = new HashMap<>();
	private TenantAwareDAO daoRestrito;
	private LoginState login;
	private String ip = "10.0.0.1";
	private boolean https;
	private HttpServletRequest request;
	private HttpServletResponse response;
	private StringWriter corpo;
	private int status;
	private int sequencia = 0;

	@Override
	protected void before() {
		super.before();
		this.anonimo();
		this.iniciarRequisicao();
		atual = this;
	}

	// ---------------------------------------------------------------- massa de dados

	public Company instituicao(String nome) {
		Company company = new Company();
		company.setName(nome);
		company.setLogo("logo.png");
		return this.salvar(company);
	}

	public CompanyDomain dominio(Company company, String host) {
		CompanyDomain domain = new CompanyDomain();
		domain.setCompany(company);
		domain.setHost(host);
		domain.setBaseUrl("https://" + host + "/");
		return this.salvar(domain);
	}

	public User usuario(String email, AccessLevels nivelGlobal) {
		User user = new User();
		user.setName("Usuário " + email);
		user.setEmail(email);
		user.setCpf("cpf-" + (++this.sequencia));
		user.setCellphone("cel-" + this.sequencia);
		user.setActive(true);
		user.setEmailVerified(true);
		user.setAccessLevel(nivelGlobal.getLevel());
		return this.salvar(user);
	}

	public CompanyUser vincular(User user, Company company, AccessLevels nivel) {
		CompanyUser vinculo = new CompanyUser();
		vinculo.setUser(user);
		vinculo.setCompany(company);
		vinculo.setAccessLevel(nivel.getLevel());
		return this.salvar(vinculo);
	}

	public User membro(String email, Company company, AccessLevels nivel) {
		User user = this.usuario(email, AccessLevels.NONE);
		this.vincular(user, company, nivel);
		return user;
	}

	public void conceder(User user, Company company, Class<? extends Permission> permissao) {
		UserPermission permission = new UserPermission();
		permission.setUser(user);
		permission.setCompany(company);
		permission.setPermission(permissao.getCanonicalName());
		permission.setRevoked(false);
		this.salvar(permission);
	}

	// ---------------------------------------------------------------- contexto da requisição

	public Cenario em(CompanyDomain domain) {
		return this.cabecalho("Host", domain == null ? "desconhecido" : domain.getHost());
	}

	/** Navegador novo: sem sessão e sem cookies. */
	public Cenario anonimo() {
		this.cookies.clear();
		return this.sessaoExpirada();
	}

	/** O servidor descartou a sessão HTTP, mas o navegador continua com os cookies. */
	public Cenario sessaoExpirada() {
		this.login = new LoginState();
		return this;
	}

	/** Autentica o usuário. O nível e as permissões vêm do banco a cada requisição, como em produção. */
	public Cenario como(User user) {
		this.iniciarRequisicao();
		UserAccessToken token = new UserAccessToken();
		token.setRawToken("sessao-" + (++this.sequencia));
		token.setUser(this.dao().exists(user.getId(), User.class));
		token.setCreation(new Date());
		token.setCreationIp(this.ip);
		token.setExpiration(new Date(System.currentTimeMillis() + 3600000L));
		this.salvar(token);
		this.login = new LoginState();
		this.login.setTokenDigest(token.getToken());
		return this;
	}

	public Cenario cabecalho(String nome, String valor) {
		this.cabecalhos.put(nome, valor);
		return this;
	}

	public Cenario ip(String ip) {
		this.ip = ip;
		return this;
	}

	/** Define um context-param do web.xml. */
	public Cenario parametroDeContexto(String nome, String valor) {
		this.parametros.put(nome, valor);
		return this;
	}

	/** Substitui uma dependência em todas as requisições do cenário. */
	public <T> T fixar(Class<T> tipo, T objeto) {
		this.fixos.put(tipo, objeto);
		return objeto;
	}

	public LoginState login() {
		return this.login;
	}

	/** Consultas sem filtro de instituição feitas desde o início do cenário. */
	public List<TenantViolationException> violacoes() {
		return this.violacoes;
	}

	public HttpServletRequest request() {
		return this.request;
	}

	// ---------------------------------------------------------------- execução

	/** Chama o método do controller com os argumentos já convertidos. */
	public Resposta executar(Class<?> controller, String metodo, Object... args) {
		this.iniciarRequisicao();
		return this.invocar(controller, metodo(controller, metodo, args.length), args);
	}

	public Resposta executar(Method rota, Object... args) {
		this.iniciarRequisicao();
		return this.invocar(rota.getDeclaringClass(), rota, args);
	}

	/** Chama o método convertendo o JSON nos parâmetros, como faz o VRaptor. */
	public Resposta enviarJson(Class<?> controller, String metodo, String json, Object... argsDaUrl) {
		this.iniciarRequisicao();
		Method method = metodo(controller, metodo, -1);
		JsonObject raiz = new JsonParser().parse(json).getAsJsonObject();
		Parameter[] parametros = new ParanamerNameProvider().parametersFor(method);
		Object[] args = new Object[parametros.length];
		int daUrl = 0;
		for (int i = 0; i < parametros.length; i++) {
			JsonElement valor = raiz.get(parametros[i].getName());
			if (valor != null) {
				args[i] = gsonWrapper().create().fromJson(valor, parametros[i].getParameterizedType());
			} else if (daUrl < argsDaUrl.length) {
				args[i] = argsDaUrl[daUrl++];
			} else if (method.getParameterTypes()[i].isPrimitive()) {
				throw new IllegalArgumentException("Falta o parâmetro " + parametros[i].getName());
			}
		}
		return this.invocar(controller, method, args);
	}

	private Resposta invocar(Class<?> controller, Method method, Object[] args) {
		ControllerMethod controllerMethod = DefaultControllerMethod.instanceFor(controller, method);
		PermissionInterceptor permissoes = this.obter(PermissionInterceptor.class);
		final boolean[] liberado = { !permissoes.accepts(controllerMethod) };
		if (!liberado[0]) {
			permissoes.intercept(new InterceptorStack() {
				@Override
				public void next(ControllerMethod metodo, Object instancia) {
					liberado[0] = true;
				}

				@Override
				public void start() {
					liberado[0] = true;
				}
			}, controllerMethod, null);
		}
		if (liberado[0]) {
			try {
				method.setAccessible(true);
				method.invoke(this.obter(controller), args);
				// Sem isto, o VRaptor procura uma página JSP com o nome do método, e a resposta vira um erro 404.
				if (Mockito.mockingDetails(this.escopo.get(Result.class)).getInvocations().isEmpty()) {
					throw new AssertionError("A rota não encerrou a resposta: " + method);
				}
			} catch (InvocationTargetException ex) {
				throw new AssertionError("O controller lançou uma exceção", ex.getCause());
			} catch (IllegalAccessException | IllegalArgumentException ex) {
				throw new AssertionError("Argumentos inválidos para " + method, ex);
			}
		}
		Resposta resposta = new Resposta(this.status, this.corpo.toString());
		this.novaRequisicao();
		return resposta;
	}

	private static Method metodo(Class<?> controller, String nome, int quantidade) {
		Method encontrado = null;
		for (Method method : controller.getDeclaredMethods()) {
			if (method.getName().equals(nome) && !method.isSynthetic()
					&& (quantidade < 0 || method.getParameterTypes().length == quantidade)) {
				if (encontrado != null) {
					throw new IllegalArgumentException("Método ambíguo: " + nome);
				}
				encontrado = method;
			}
		}
		if (encontrado == null) {
			throw new IllegalArgumentException("Método não encontrado: " + controller.getSimpleName() + "." + nome);
		}
		return encontrado;
	}

	// ---------------------------------------------------------------- injeção de dependências

	/** Obtém um BS em uma requisição nova, para testar regras sem passar pelo controller. */
	public <T> T executarBS(Class<T> tipo) {
		this.iniciarRequisicao();
		return this.obter(tipo);
	}

	/** Obtém um componente da aplicação com as dependências injetadas. */
	@SuppressWarnings("unchecked")
	public <T> T obter(Class<T> tipo) {
		if (tipo == HibernateDAO.class || tipo == TenantAwareDAO.class) {
			return (T) this.daoDaRequisicao();
		}
		if (tipo == SessionManager.class) {
			return (T) this.sessionManager();
		}
		if (tipo == LoginState.class) {
			return (T) this.login;
		}
		if (tipo == GsonSerializerBuilder.class) {
			return (T) gsonWrapper();
		}
		if (this.fixos.containsKey(tipo)) {
			return (T) this.fixos.get(tipo);
		}
		if (this.escopo.containsKey(tipo)) {
			return (T) this.escopo.get(tipo);
		}
		Object objeto;
		if (instanciavel(tipo)) {
			objeto = instanciar(tipo);
			this.escopo.put(tipo, objeto);
			this.injetar(objeto);
		} else {
			objeto = Mockito.mock(tipo);
			this.escopo.put(tipo, objeto);
		}
		return (T) objeto;
	}

	private void injetar(Object objeto) {
		for (Class<?> classe = objeto.getClass(); classe != Object.class; classe = classe.getSuperclass()) {
			for (Field campo : classe.getDeclaredFields()) {
				if (!campo.isAnnotationPresent(Inject.class)) {
					continue;
				}
				Object valor = campo.isAnnotationPresent(Current.class)
						? this.obter(CurrentDomainProducer.class).getInstance()
						: this.obter(campo.getType());
				definir(objeto, campo, valor);
			}
		}
	}

	/** DAO restrito à instituição da requisição, como em produção. */
	private TenantAwareDAO daoDaRequisicao() {
		if (this.daoRestrito == null) {
			this.daoRestrito = new TenantAwareDAO(this.sessionManager());
			this.injetar(this.daoRestrito);
		}
		return this.daoRestrito;
	}

	/** Volta ao DAO sem restrição, usado para montar a massa de dados. */
	@Override
	public void novaRequisicao() {
		this.destruirEscopo();
		if (this.daoRestrito != null) {
			this.daoRestrito.release();
			this.daoRestrito = null;
		}
		super.novaRequisicao();
	}

	private static boolean instanciavel(Class<?> tipo) {
		if (tipo.isInterface() || Modifier.isAbstract(tipo.getModifiers()) || Modifier.isFinal(tipo.getModifiers())
				|| !(tipo.getName().startsWith("org.forpdi.") || tipo.getName().startsWith("org.forrisco."))
				|| (tipo.isAnnotationPresent(ApplicationScoped.class))) {
			return false;
		}
		for (Constructor<?> construtor : tipo.getDeclaredConstructors()) {
			if (construtor.getParameterTypes().length == 0) {
				return true;
			}
		}
		return false;
	}

	private Object instanciar(Class<?> tipo) {
		try {
			for (Constructor<?> construtor : tipo.getDeclaredConstructors()) {
				if (construtor.isAnnotationPresent(Inject.class)) {
					Object[] args = new Object[construtor.getParameterTypes().length];
					for (int i = 0; i < args.length; i++) {
						args[i] = this.obter(construtor.getParameterTypes()[i]);
					}
					return construtor.newInstance(args);
				}
			}
			Constructor<?> construtor = tipo.getDeclaredConstructor();
			construtor.setAccessible(true);
			return construtor.newInstance();
		} catch (ReflectiveOperationException ex) {
			throw new AssertionError("Não foi possível instanciar " + tipo, ex);
		}
	}

	/** Define um campo privado, inclusive de superclasses. */
	public static void definir(Object objeto, String nome, Object valor) {
		for (Class<?> classe = objeto.getClass(); classe != null; classe = classe.getSuperclass()) {
			try {
				definir(objeto, classe.getDeclaredField(nome), valor);
				return;
			} catch (NoSuchFieldException ex) {
				// procura na superclasse
			}
		}
		throw new IllegalArgumentException("Campo inexistente: " + nome);
	}

	private static void definir(Object objeto, Field campo, Object valor) {
		try {
			campo.setAccessible(true);
			campo.set(objeto, valor);
		} catch (IllegalAccessException ex) {
			throw new AssertionError(ex);
		}
	}

	// ---------------------------------------------------------------- infraestrutura web

	/** Se as próximas requisições chegam por HTTPS. */
	public void porHttps(boolean https) {
		this.https = https;
	}

	private void iniciarRequisicao() {
		this.novaRequisicao();
		this.escopo = new HashMap<>();
		this.status = 200;
		this.corpo = new StringWriter();

		this.request = Mockito.mock(HttpServletRequest.class);
		HttpSession http = Mockito.mock(HttpSession.class);
		Mockito.when(this.request.getSession()).thenReturn(http);
		Mockito.when(this.request.getSession(Mockito.anyBoolean())).thenReturn(http);
		Mockito.when(this.request.getRemoteAddr()).thenReturn(this.ip);
		Mockito.when(this.request.isSecure()).thenReturn(this.https);
		ServletContext contexto = Mockito.mock(ServletContext.class);
		Mockito.when(contexto.getInitParameter(Mockito.anyString()))
				.thenAnswer(chamada -> this.parametros.get(chamada.<String>getArgument(0)));
		Mockito.when(this.request.getServletContext()).thenReturn(contexto);
		Mockito.when(this.request.getHeader(Mockito.anyString()))
				.thenAnswer(chamada -> this.cabecalhos.get(chamada.<String>getArgument(0)));
		Mockito.when(this.request.getContextPath()).thenReturn("/plataforma-for");
		Mockito.when(this.request.getCookies()).thenAnswer(chamada -> this.cookiesDoNavegador());

		this.response = Mockito.mock(HttpServletResponse.class);
		try {
			Mockito.when(this.response.getWriter()).thenReturn(new PrintWriter(this.corpo));
			Mockito.when(this.response.getOutputStream()).thenReturn(this.saidaBinaria());
		} catch (java.io.IOException ex) {
			throw new AssertionError(ex);
		}
		Mockito.doAnswer(chamada -> this.status = chamada.<Integer>getArgument(0)).when(this.response)
				.setStatus(Mockito.anyInt());
		Mockito.doAnswer(chamada -> {
			Cookie cookie = chamada.getArgument(0);
			this.cookies.put(cookie.getName(), cookie.getValue());
			this.atributosDoCookie = "; Max-Age=" + cookie.getMaxAge() + "; Path=" + cookie.getPath()
					+ (cookie.isHttpOnly() ? "; HttpOnly" : "") + (cookie.getSecure() ? "; Secure" : "");
			return null;
		}).when(this.response).addCookie(Mockito.any());

		this.cabecalhosDaResposta = new HashMap<>();
		Mockito.doAnswer(chamada -> this.cabecalhosDaResposta.put(chamada.getArgument(0), chamada.getArgument(1)))
				.when(this.response).setHeader(Mockito.anyString(), Mockito.anyString());

		Result result = Mockito.mock(Result.class, Mockito.RETURNS_DEEP_STUBS);
		Mockito.doAnswer(chamada -> this.status = 404).when(result).notFound();
		Mockito.doAnswer(chamada -> this.serializacao()).when(result).use(Results.json());

		this.escopo.put(HttpServletRequest.class, this.request);
		this.escopo.put(HttpServletResponse.class, this.response);
		this.escopo.put(Result.class, result);
	}

	private ServletOutputStream saidaBinaria() {
		ByteArrayOutputStream destino = new ByteArrayOutputStream();
		this.binario = destino;
		return new ServletOutputStream() {
			@Override
			public void write(int b) {
				destino.write(b);
			}

			@Override
			public boolean isReady() {
				return true;
			}

			@Override
			public void setWriteListener(WriteListener listener) {
				throw new UnsupportedOperationException();
			}
		};
	}

	/** Conteúdo do arquivo devolvido pela última requisição. */
	public byte[] arquivoDaResposta() {
		return this.binario.toByteArray();
	}

	public String cabecalhoDaResposta(String nome) {
		return this.cabecalhosDaResposta.get(nome);
	}

	/** Encerra os componentes da requisição, como faz o CDI. */
	private void destruirEscopo() {
		for (Object objeto : this.escopo.values()) {
			for (Method metodo : objeto.getClass().getDeclaredMethods()) {
				if (metodo.isAnnotationPresent(PreDestroy.class)) {
					try {
						metodo.setAccessible(true);
						metodo.invoke(objeto);
					} catch (ReflectiveOperationException ex) {
						throw new AssertionError(ex);
					}
				}
			}
		}
		this.escopo = new HashMap<>();
	}

	private Cookie[] cookiesDoNavegador() {
		List<Cookie> recebidos = new ArrayList<>();
		for (Map.Entry<String, String> cookie : this.cookies.entrySet()) {
			recebidos.add(new Cookie(cookie.getKey(), cookie.getValue()));
		}
		return recebidos.toArray(new Cookie[0]);
	}

	/** Atributos do cookie gravado por último. */
	public String atributosDoCookie() {
		return this.atributosDoCookie;
	}

	private JSONSerialization serializacao() {
		return new GsonJSONSerialization(this.response, new DefaultTypeNameExtractor(), gsonWrapper(),
				Mockito.mock(br.com.caelum.vraptor.environment.Environment.class), new DefaultReflectionProvider());
	}

	/** Só o conversor de datas: com ele, o CDI não entrega os demais, porque é uma alternativa de maior prioridade. */
	private static GsonBuilderWrapper gsonWrapper() {
		List<JsonSerializer<?>> serializers = Collections.<JsonSerializer<?>>singletonList(new GsonBrazilianDateConverter());
		List<JsonDeserializer<?>> deserializers = Collections.<JsonDeserializer<?>>singletonList(
				new GsonBrazilianDateConverter());
		DefaultReflectionProvider reflection = new DefaultReflectionProvider();
		return new GsonBuilderWrapper(instancias(serializers), instancias(deserializers), new Serializee(reflection),
				reflection);
	}

	@SuppressWarnings("unchecked")
	private static <T> Instance<T> instancias(List<T> itens) {
		Instance<T> instancia = Mockito.mock(Instance.class);
		Mockito.when(instancia.iterator()).thenAnswer(chamada -> itens.iterator());
		return instancia;
	}

	/** Atende às chamadas a CDI.current() feitas pelo código da aplicação. */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static void registrarCDI() {
		final CDI cdi = Mockito.mock(CDI.class);
		Mockito.when(cdi.select(Mockito.any(Class.class))).thenAnswer(chamada -> {
			Instance instancia = Mockito.mock(Instance.class);
			Object objeto = atual.obter(chamada.<Class<?>>getArgument(0));
			Mockito.when(instancia.get()).thenReturn(objeto);
			return instancia;
		});
		CDI.setCDIProvider(new CDIProvider() {
			@Override
			public CDI<Object> getCDI() {
				return cdi;
			}
		});
	}
}
