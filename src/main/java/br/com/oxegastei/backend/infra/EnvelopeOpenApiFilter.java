package br.com.oxegastei.backend.infra;

import java.util.List;
import java.util.Map;

import org.eclipse.microprofile.openapi.OASFactory;
import org.eclipse.microprofile.openapi.OASFilter;
import org.eclipse.microprofile.openapi.models.media.Content;
import org.eclipse.microprofile.openapi.models.media.MediaType;
import org.eclipse.microprofile.openapi.models.media.Schema;
import org.eclipse.microprofile.openapi.models.responses.APIResponse;

public class EnvelopeOpenApiFilter implements OASFilter {

    @Override
    public APIResponse filterAPIResponse(APIResponse response) {
        Content content = response.getContent();
        if (content == null) {
            content = OASFactory.createContent();
            response.setContent(content);
        }

        Map<String, MediaType> mediaTypes = content.getMediaTypes();
        if (mediaTypes == null || mediaTypes.isEmpty()) {
            mediaTypes = new java.util.LinkedHashMap<>();
            content.setMediaTypes(mediaTypes);
            mediaTypes.put("application/json", OASFactory.createMediaType());
        }

        for (MediaType mediaType : mediaTypes.values()) {
            Schema original = mediaType.getSchema();
            if (isEnvelope(original)) {
                continue;
            }
            mediaType.setSchema(envelopeSchema(original));
        }
        return response;
    }

    private Schema envelopeSchema(Schema dataSchema) {
        Schema nullableDataSchema = dataSchema;
        if (nullableDataSchema == null) {
            nullableDataSchema = OASFactory.createSchema()
                    .addType(Schema.SchemaType.OBJECT)
                    .addType(Schema.SchemaType.NULL)
                    .description("Retorno do endpoint ou null.");
        }

        Schema mensagemSchema = OASFactory.createSchema()
                .addType(Schema.SchemaType.OBJECT)
                .addProperty("tipo", OASFactory.createSchema()
                        .addType(Schema.SchemaType.STRING)
                        .enumeration(List.of("INFO", "ALERTA", "ERRO")))
                .addProperty("codigo", OASFactory.createSchema()
                        .addType(Schema.SchemaType.STRING)
                        .pattern("^(INF|ALT|ERR)-[0-9]{4}$"))
                .addProperty("mensagem", OASFactory.createSchema().addType(Schema.SchemaType.STRING))
                .addRequired("tipo")
                .addRequired("codigo")
                .addRequired("mensagem");

        Schema mensagensSchema = OASFactory.createSchema()
                .addType(Schema.SchemaType.ARRAY)
                .items(mensagemSchema);

        return OASFactory.createSchema()
                .addType(Schema.SchemaType.OBJECT)
                .addProperty("data", nullableDataSchema)
                .addProperty("mensagens", mensagensSchema)
                .addRequired("data")
                .addRequired("mensagens")
                .description("Envelope padrão de resposta da API.");
    }

    private boolean isEnvelope(Schema schema) {
        return schema != null && schema.getProperties() != null
                && schema.getProperties().containsKey("data")
                && schema.getProperties().containsKey("mensagens");
    }
}
