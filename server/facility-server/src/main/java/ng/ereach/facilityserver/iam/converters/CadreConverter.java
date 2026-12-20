package ng.ereach.facilityserver.iam.converters;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import ng.ereach.facilityserver.iam.entities.enums.Cadre;

@Converter(autoApply = true)
public class CadreConverter implements AttributeConverter<Cadre, String> {

    @Override
    public String convertToDatabaseColumn(Cadre attribute) {
        return attribute == null ? null : attribute.getCode();
    }

    @Override
    public Cadre convertToEntityAttribute(String dbData) {
        return dbData == null ? null : Cadre.fromCode(dbData);
    }
}
