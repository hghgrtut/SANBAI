package by.rowing.sanbaiteam.server

import java.nio.file.Path
import org.junit.Rule
import org.junit.rules.TemporaryFolder

internal abstract class ApiTestBase {

    @Rule
    @JvmField
    val tempFolder = TemporaryFolder()

    protected fun tempDir(): Path = tempFolder.newFolder().toPath()
}
