//
// Unpacks .tar.gz archives, in which Azul gives out Java for Linux and the Mac. Zip archives go through Setup in
// modern/start, which knows neither links nor which files are programs.
//

#ifndef ATW_CORE_VERSIONS_TARBALL_H
#define ATW_CORE_VERSIONS_TARBALL_H

#include <QString>

namespace Tarball {

bool is(const QString& archive);
// Everything in it goes below folder, without the first strip folders of its name. Returns what went wrong, or an empty string.
// Nothing gets out of the folder, not through a link either.
QString unpack(const QString& archive, const QString& folder, int strip);

} // namespace Tarball

#endif // ATW_CORE_VERSIONS_TARBALL_H
