package escoria.proofs.cp3;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.value.ObservableValue;
import javafx.scene.layout.Region;

public interface ValueEditor<T> {
    Region getNode();
    ObservableValue<T> valueProperty();
    T getValue();
    void setValue(T value);
    ReadOnlyBooleanProperty validProperty();
    ReadOnlyStringProperty errorProperty();
}
