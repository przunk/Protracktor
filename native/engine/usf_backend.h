// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

#pragma once

#include "engine.h"

namespace protracktor {

bool recognisesUsf(const std::vector<char> &bytes);
std::vector<std::string> usfLibraryNames(const std::vector<char> &bytes);
std::unique_ptr<Backend> openUsf(const std::vector<char> &bytes, const std::string &name,
                                 const std::vector<Companion> &companions);

} // namespace protracktor
