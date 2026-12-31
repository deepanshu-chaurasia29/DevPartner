import { createRequire } from 'node:module'
import { skillError } from './src/features/skills/skills.js'

const require = createRequire(import.meta.url)
const devicon = require('@iconify-json/devicon/icons.json')
const simpleIcons = new Map(Object.values(require('simple-icons')).map(icon => [icon.slug, icon]))

// The first entry is the saved skill. The remaining names also match the logo and search.
const labels = {
  java: ['Java'], javascript: ['JavaScript', 'JS'], typescript: ['TypeScript', 'TS'],
  github: ['GitHub'], maven: ['Maven', 'Apache Maven', 'mvn'], gradle: ['Gradle'],
  springboot: ['SpringBoot', 'Spring Boot'], spring: ['Spring', 'Spring Framework'],
  apachekafka: ['Kafka', 'Apache Kafka'], apachespark: ['Spark', 'Apache Spark'],
  apacheairflow: ['Airflow', 'Apache Airflow'], apachejmeter: ['JMeter', 'Apache JMeter'],
  cplusplus: ['C++', 'cpp', 'cplusplus'], csharp: ['C#', 'csharp'], fsharp: ['F#', 'fsharp'],
  'dot-net': ['.NET', 'dotnet'], dotnetcore: ['.NETCore', 'dotnet core'],
  html5: ['HTML', 'HTML5'], css: ['CSS'], css3: ['CSS3'],
  react: ['React', 'ReactJS', 'React.js'], reactnative: ['ReactNative'],
  nodejs: ['Node.js', 'nodejs', 'node'], nextjs: ['Next.js', 'nextjs'],
  vuejs: ['Vue.js', 'vue', 'vuejs'], express: ['Express', 'Express.js'],
  nestjs: ['NestJS', 'nest.js'], nuxtjs: ['Nuxt', 'nuxt.js'], vite: ['Vite'],
  json: ['JSON'], yaml: ['YAML'], xml: ['XML'], jax: ['JAX'],
  python: ['Python', 'py'], go: ['Go', 'Golang'], rust: ['Rust'], kotlin: ['Kotlin'],
  postgresql: ['PostgreSQL', 'Postgres'], mysql: ['MySQL'], mongodb: ['MongoDB'],
  microsoftsqlserver: ['SQLServer', 'MSSQL', 'Microsoft SQL Server'], sqlite: ['SQLite'],
  amazonwebservices: ['AWS', 'Amazon Web Services'], azure: ['Azure', 'Microsoft Azure'],
  googlecloud: ['GoogleCloud', 'GCP'], kubernetes: ['Kubernetes', 'k8s'],
  vscode: ['VSCode', 'Visual Studio Code'], intellij: ['IntelliJ', 'IntelliJ IDEA'],
  visualstudio: ['VisualStudio'], junit: ['JUnit'], jupyter: ['Jupyter'],
  jenkins: ['Jenkins'], postman: ['Postman'], fastapi: ['FastAPI'], flask: ['Flask'],
  tailwindcss: ['TailwindCSS', 'Tailwind'], d3js: ['D3.js'], threejs: ['Three.js'],
  socketio: ['Socket.IO'], windows11: ['Windows', 'Windows11'], nginx: ['NGINX'],
  pytorch: ['PyTorch'], scikitlearn: ['Scikit-learn', 'sklearn'], tensorflow: ['TensorFlow'],
  hibernate: ['Hibernate'], githubactions: ['GitHubActions'], graphql: ['GraphQL'],
  npm: ['npm'], unity: ['Unity'], unrealengine: ['UnrealEngine'], openai: ['OpenAI'],
  rails: ['Rails', 'Ruby on Rails'], circle: ['CircleCI'], djangorest: ['DjangoREST'],
  githubcodespaces: ['GitHubCodespaces'], microsoftgraph: ['MicrosoftGraph'],
  azuresqldatabase: ['AzureSQLDatabase'], microsoftentraid: ['MicrosoftEntraID'],
  oraclecloudintegrator: ['OracleCloudIntegrator'], mysqlworkbench: ['MySQLWorkbench'],
  sqldeveloper: ['SQLDeveloper'], plsql: ['PL/SQL', 'PLSQL'], openapiinitiative: ['OpenAPI'],
  tomcat: ['Tomcat', 'Apache Tomcat'], cassandra: ['Cassandra', 'Apache Cassandra'],
  groovy: ['Groovy', 'Apache Groovy'], gemini: ['Gemini', 'Google Gemini'],
  denojs: ['Deno', 'denojs'], jwt: ['JWT', 'JSON Web Tokens'], godot: ['Godot', 'Godot Engine'],
  wasm: ['WebAssembly', 'wasm'], rollup: ['Rollup', 'rollup.js'], bash: ['Bash', 'GNU Bash'],
  apacheignite: ['ApacheIgnite'], apacheant: ['Ant', 'Apache Ant'], googlebigquery: ['BigQuery','Google BigQuery'],
  cypressio: ['Cypress'], angularjs: ['AngularJS'], linux: ['Linux'], cli: ['CLI'],
}
const extras = ('django graphql elasticstack gitextensions openjdk apacheant apachehbase apachehive apachepulsar ' +
  'googlecloudstorage googlebigquery googlepubsub googlecloudspanner googledrive googlemaps googlesheets ' +
  'googleplay langchain langgraph mistralai anthropic perplexity openapiinitiative openid auth0 webrtc argo ' +
  'hashicorp reacthookform reactquery radixui shadcnui daisyui headlessui mantine jest axios zod cloudinary ' +
  'rescript strapi contentful shopify framer scipy geopandas polars mlflow espressif mqtt springsecurity ' +
  'githubpages clickup asana zoom stripe paypal spotify obsstudio upstash cockroachlabs planetscale hasura ' +
  'prettier esbuild swc junit5 less mdx rustdesk webauthn openvpn autodesk autocad wasmcloud').split(' ')

// Skills without a brand use topic icons in the same picker.
const topics = {
  database: 'SQL NoSQL DBMS RDBMS PL/SQL JDBC JPA JPQL DataModeling DatabaseDesign DataWarehousing ETL StoredProcedures DatabaseIndexing DatabaseOptimization DatabaseManagement DataEngineering DataMining DataVisualization APIIntegration PowerBI Tableau Excel',
  server: 'Backend DevOps CI/CD REST RESTfulAPI SOAP Microservices SystemDesign DistributedSystems CloudComputing Networking WebSocket STOMP TCP/IP HTTP HTTPS DNS OAuth OAuth2 MVC WebServices LinuxAdministration',
  code: 'DSA DataStructures Algorithms OOP OOPs DesignPatterns SOLID CleanCode TDD UnitTesting Testing QA Automation Frontend FullStack WebDevelopment MobileDevelopment MERN MEAN JSP Servlets JavaEE JavaFX SpringMVC SpringDataJPA SpringSecurity SpringCloud SpringBatch SpringWebFlux Multithreading OpenSource CompetitiveProgramming Lombok Mockito MapStruct JUnitTesting TestNG RestAssured IntegrationTesting Microfrontends AndroidDevelopment iOSDevelopment WebDesign FullStackDevelopment Debugging DependencyInjection AOP JVM JavaCollections JavaStreams MavenWrapper',
  brain: 'AI ML MachineLearning DeepLearning DataScience DataAnalysis DataAnalytics NLP ComputerVision GenerativeAI LLM RAG PromptEngineering NeuralNetworks Statistics Mathematics',
  design: 'UI UX UI/UX UIDesign UXDesign WebDesign GraphicDesign ProductDesign Wireframing Prototyping Typography Accessibility',
  users: 'Agile Scrum Kanban PairProgramming CodeReview Communication Collaboration Leadership Mentoring ProblemSolving ProjectManagement ProductManagement TechnicalWriting PublicSpeaking',
  chip: 'IoT Arduino EmbeddedSystems Robotics VLSI Electronics OperatingSystems ComputerArchitecture Cybersecurity Blockchain AR VR GameDevelopment',
}

export function createLibrary() {
  const records = new Map()
  const images = new Map()
  function add(slug, svg) {
    const title = simpleIcons.get(slug)?.title.replace(/\s/g, '')
    const [name, ...aliases] = labels[slug] || [title && !skillError(title) ? title : slug[0].toUpperCase() + slug.slice(1)]
    if (records.has(name.toLowerCase()) || skillError(name)) return
    const filename = '/skill-icons/' + slug + '.svg'
    records.set(name.toLowerCase(), [name, filename, ...aliases])
    images.set(filename, svg)
  }
  for (const [key, icon] of Object.entries(devicon.icons)) {
    const slug = key.replace(/-wordmark$/, '')
    if (key !== slug && devicon.icons[slug]) continue
    if (slug.includes('-') && slug !== 'dot-net') continue
    add(slug, '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ' + (icon.width || devicon.width) + ' ' +
      (icon.height || devicon.height) + '">' + icon.body + '</svg>')
  }
  for (const slug of extras) {
    const icon = simpleIcons.get(slug)
    if (icon && !devicon.icons[slug]) add(slug, icon.svg)
  }
  for (const [category, terms] of Object.entries(topics)) {
    for (const name of terms.split(' ')) {
      if (!records.has(name.toLowerCase())) records.set(name.toLowerCase(), [name, category])
    }
  }
  records.delete('ml')
  records.get('machinelearning').push('ML', 'Machine Learning')
  return { entries: Array.from(records.values()), images }
}

// Vite ships just a name index in JavaScript. Browsers request the individual logos they display.
export function skillAssets() {
  const { entries, images } = createLibrary()
  const id = 'virtual:skill-library'
  return {
    name: 'devpartner-skills',
    resolveId(source) { if (source === id) return '\0' + id },
    load(source) { if (source === '\0' + id) return 'export default ' + JSON.stringify(entries) },
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        const svg = images.get(req.url?.split('?')[0])
        if (!svg) return next()
        res.setHeader('Content-Type', 'image/svg+xml')
        res.end(svg)
      })
    },
    generateBundle() {
      for (const [path, source] of images) this.emitFile({ type: 'asset', fileName: path.slice(1), source })
    },
  }
}
