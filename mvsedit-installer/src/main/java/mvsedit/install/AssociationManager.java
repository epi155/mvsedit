package mvsedit.install;

import java.io.IOException;

public interface AssociationManager {
  void register(InstallLayout layout, boolean assocTxt) throws IOException;
  void unregister(InstallLayout layout) throws IOException;
}
