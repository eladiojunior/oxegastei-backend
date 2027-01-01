# Arquitetura e operação

Aplicação Java 21, Quarkus 3.33.1, Quarkus REST, MongoDB com Panache, SmallRye JWT, OpenAPI e Health. MapStruct gera os mapeamentos na compilação. A raiz REST é `/api/v1`.

- `resource/`: endpoints e tratamento de erros; `services/`: regras e acesso a documentos.
- `br.com.oxegastei.backend.entites/`: documentos MongoDB e `DocumentoBase`, que usa identificadores ObjectId.
- `models/`: contratos de entrada e saída; `helper/MapperHelper.java`: conversões.
- `src/main/resources/application.yml`: configuração. O script SQL e dataset antigos são legados, não alimentam o MongoDB.

## Execução

O Quarkus lê o `.env` no diretório de execução. Para rodar a partir da raiz do projeto, configure nesse arquivo `GASTEI_MONGODB_CONNECTION_STRING` e `GASTEI_MONGODB_DATABASE`. Informe as credenciais na URI (com `authSource` se necessário) ou em `GASTEI_MONGODB_USERNAME` e `GASTEI_MONGODB_PASSWORD`. `SMALLRYE_JWT_SIGN_KEY_LOCATION` aponta para a chave privada em `secrets/privateKey.pem`, ignorada pelo Git; `MP_JWT_VERIFY_PUBLICKEY_LOCATION` aponta para `publicKey.pem` no classpath. `GenerateKeys.java` gera as chaves nesses locais. O envio de códigos de ativação e login usa SMTP, configurado por `GASTEI_MAIL_HOST`, `GASTEI_MAIL_PORT`, `GASTEI_MAIL_USERNAME`, `GASTEI_MAIL_PASSWORD`, `GASTEI_MAIL_FROM` e `GASTEI_MAIL_START_TLS`. Configure o host e a porta conforme o servidor SMTP do ambiente. Configure também `GASTEI_AUTH_CODE_HMAC_SECRET` com um segredo aleatório de pelo menos 32 bytes e, opcionalmente, `GASTEI_AUTH_CODE_EXPIRATION_SECONDS`. O arquivo `.env` é ignorado pelo Git. A aplicação não importa os dados do SQL Server automaticamente.

Com JDK 21 e Maven instalado, use `mvn compile quarkus:dev`, `mvn package` e `java -jar target/quarkus-app/quarkus-run.jar`. A porta padrão é 8080. O Maven Wrapper deste checkout está incompleto: falta `.mvn/wrapper/maven-wrapper.properties`. OpenAPI usa `/q/openapi`; Swagger UI normalmente usa `/q/swagger-ui`, conforme perfil/configuração.

O envio real de e-mails é habilitado por padrão; `GASTEI_MAIL_MOCK=true` ativa o modo simulado, que imprime o conteúdo das mensagens no console. O perfil `%test` mantém o modo simulado ligado para evitar envios reais durante os testes.

Os documentos usam `_id` BSON ObjectId. A API e o JWT representam IDs como strings hexadecimais de 24 caracteres; referências entre documentos são strings. Dados criados no formato antigo não são compatíveis.


## Testes e consistência

`mvn test` usa por padrão um servidor compatível com MongoDB em memória, iniciado e encerrado pelo teste. Opcionalmente, `GASTEI_TEST_MONGODB_URI` aponta para uma instância externa: nesse caso um banco aleatório `GASTEI_test_<uuid>` é criado e removido ao final, exigindo permissão de criação e remoção. Não use dados reais de produção. O servidor em memória não substitui validação na versão real do MongoDB.

O servidor informado se apresentou como standalone. Não há transações multidocumento configuradas: falhas podem deixar gravações parciais em operações de parcelas e históricos. Valide esse requisito antes de produção. O repositório analisado não expõe metadados `.git`; não confunda `target/` com código-fonte.

## Publicação com Docker

O `Dockerfile` da raiz compila e empacota a aplicação com Java 21; o servidor precisa apenas de Docker com Compose. Os arquivos de `src/main/docker` são os modelos originais do Quarkus e não são usados aqui.

A publicação é feita deste projeto, com o Docker CLI e o plugin Compose, apontando para o servidor por um contexto SSH, de preferência com autenticação por chave. O `.env` é lido do computador que publica.

A chave privada fica no volume `oxegastei-chaves` do servidor. Crie-o uma vez, e repita a cópia ao trocar a chave:

```powershell
docker context use <contexto-do-servidor>
docker volume create oxegastei-chaves
docker run -d --name chaves-tmp -v oxegastei-chaves:/s alpine sleep 120
docker cp secrets/privateKey.pem chaves-tmp:/s/privateKey.pem
docker exec chaves-tmp sh -c "chown 10001 /s/privateKey.pem && chmod 400 /s/privateKey.pem"
docker rm -f chaves-tmp
```

Para publicar:

```powershell
docker compose up -d --build
docker compose ps
docker compose logs -f backend
```

- O contêiner usa um usuário sem privilégios, de UID `10001`, que é o dono da chave no volume.
- `localhost` no `.env` aponta para o próprio contêiner. Use o IP do servidor para MongoDB e SMTP.
- A porta publicada é `8080`; altere com `BACKEND_PORTA` no `.env`.
- O fuso `America/Sao_Paulo` está definido na imagem, pois parte das datas usa o horário local da JVM.
- A imagem não contém `.env` nem a chave privada. A chave pública é incluída na compilação: ao trocar o par, gere a imagem novamente.

## Extratos

- O arquivo OFX (até 2 MB) é lido em memória; o temporário do envio é apagado ao fim da requisição e o conteúdo não vai para o log.
- A leitura não usa analisador XML, portanto não resolve entidades externas.
- Extratos reais contêm dados pessoais: `docs/extratos/` e `*.ofx` ficam fora do git e da imagem.
- Antes de publicar a 1.1.0, aplique `docs/scripts/mongodb_extrato_index.js`.
