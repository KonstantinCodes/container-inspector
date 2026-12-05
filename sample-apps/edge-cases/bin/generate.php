<?php

/*
 * Writes the hand-shaped edge-case classes for the Container Inspector sample apps.
 * The interesting part is config/services.yaml, which wires these classes in unusual ways
 * (stacked decorators, alias chains, factories, tagged iterators/locators, lazy services,
 * abstract parents, synthetic services, odd ids, circular references, missing classes, ...).
 *
 * Usage: php bin/generate.php
 * Then:  php -d memory_limit=-1 bin/console cache:clear
 */

$src = dirname(__DIR__).'/src';

$classes = [
    // Mailer with four stacked decorators (attribute based)
    'Mailer/MailerInterface' => 'interface MailerInterface { public function send(string $to): void; }',
    'Mailer/SmtpMailer' => 'final class SmtpMailer implements MailerInterface { public function __construct(private readonly string $dsn) {} public function send(string $to): void {} }',
    'Mailer/LoggingMailer' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsDecorator(decorates: SmtpMailer::class, priority: 40)]\nfinal class LoggingMailer implements MailerInterface { public function __construct(private readonly MailerInterface \$inner) {} public function send(string \$to): void {} }",
    'Mailer/RetryingMailer' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsDecorator(decorates: SmtpMailer::class, priority: 30)]\nfinal class RetryingMailer implements MailerInterface { public function __construct(private readonly MailerInterface \$inner) {} public function send(string \$to): void {} }",
    'Mailer/MetricsMailer' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsDecorator(decorates: SmtpMailer::class, priority: 20)]\nfinal class MetricsMailer implements MailerInterface { public function __construct(private readonly MailerInterface \$inner) {} public function send(string \$to): void {} }",
    'Mailer/CircuitBreakerMailer' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsDecorator(decorates: SmtpMailer::class, priority: 10)]\nfinal class CircuitBreakerMailer implements MailerInterface { public function __construct(private readonly MailerInterface \$inner) {} public function send(string \$to): void {} }",
    'Mailer/Newsletter' => 'final class Newsletter { public function __construct(private readonly SmtpMailer|MailerInterface $mailer) {} }',

    // Formatter used in a "stack" definition
    'Formatter/FormatterInterface' => 'interface FormatterInterface { public function format(string $s): string; }',
    'Formatter/PlainFormatter' => 'final class PlainFormatter implements FormatterInterface { public function format(string $s): string { return $s; } }',
    'Formatter/UpperFormatter' => 'final class UpperFormatter implements FormatterInterface { public function __construct(private readonly FormatterInterface $inner) {} public function format(string $s): string { return strtoupper($s); } }',
    'Formatter/TrimFormatter' => 'final class TrimFormatter implements FormatterInterface { public function __construct(private readonly FormatterInterface $inner) {} public function format(string $s): string { return trim($s); } }',

    // Factories
    'Factory/Connection' => 'final class Connection { public function __construct(public readonly string $dsn) {} }',
    'Factory/ConnectionFactory' => 'final class ConnectionFactory { public static function createStatic(string $dsn): Connection { return new Connection($dsn); } public function create(string $dsn): Connection { return new Connection($dsn); } public function __invoke(): Connection { return new Connection("invokable"); } }',

    // Tagged services, iterators and locators
    'Rule/RuleInterface' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AutoconfigureTag('app.rule')]\ninterface RuleInterface {}",
    'Rule/MinLengthRule' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsTaggedItem(index: 'min_length', priority: 50)]\nfinal class MinLengthRule implements RuleInterface {}",
    'Rule/MaxLengthRule' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsTaggedItem(index: 'max_length', priority: 40)]\nfinal class MaxLengthRule implements RuleInterface {}",
    'Rule/EmailRule' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsTaggedItem(index: 'email', priority: 30)]\nfinal class EmailRule implements RuleInterface {}",
    'Rule/RegexRule' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsTaggedItem(index: 'regex', priority: 20)]\nfinal class RegexRule implements RuleInterface {}",
    'Rule/NotBlankRule' => "#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AsTaggedItem(index: 'not_blank', priority: 10)]\nfinal class NotBlankRule implements RuleInterface {}",
    'Rule/RuleEngine' => "final class RuleEngine { public function __construct(#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AutowireIterator('app.rule')] private readonly iterable \$rules) {} }",
    'Rule/RuleLocator' => "final class RuleLocator { public function __construct(#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AutowireLocator('app.rule')] private readonly \\Psr\\Container\\ContainerInterface \$rules) {} }",
    'Rule/ExplicitLocatorUser' => "final class ExplicitLocatorUser { public function __construct(#[\\Symfony\\Component\\DependencyInjection\\Attribute\\AutowireLocator([EmailRule::class, 'regex' => RegexRule::class])] private readonly \\Psr\\Container\\ContainerInterface \$rules) {} }",
    'Rule/RuleSubscriber' => 'final class RuleSubscriber implements \\Symfony\\Contracts\\Service\\ServiceSubscriberInterface { public function __construct(private readonly \\Psr\\Container\\ContainerInterface $locator) {} public static function getSubscribedServices(): array { return [EmailRule::class, "optional" => "?".RegexRule::class]; } }',
    'Rule/ManualIteratorUser' => 'final class ManualIteratorUser { public function __construct(private readonly iterable $rules, private readonly \\Closure $emailRuleClosure) {} }',

    // Lazy services
    'Lazy/HeavyService' => 'class HeavyService { public function __construct(private readonly \\App\\Factory\\Connection $connection) {} }',
    'Lazy/HeavyServiceUser' => 'final class HeavyServiceUser { public function __construct(private readonly HeavyService $heavy) {} }',

    // Abstract parent definitions
    'Repository/BaseRepository' => 'abstract class BaseRepository { public function __construct(protected readonly \\App\\Factory\\Connection $connection, protected readonly string $table) {} }',
    'Repository/UserRepository' => 'final class UserRepository extends BaseRepository {}',
    'Repository/OrderRepository' => 'final class OrderRepository extends BaseRepository {}',

    // Synthetic service (set at runtime) and its consumer
    'Synthetic/ExternalClient' => 'final class ExternalClient {}',
    'Synthetic/ExternalClientUser' => 'final class ExternalClientUser { public function __construct(private readonly ExternalClient $client) {} }',

    // Circular references, made legal with setter injection and with a lazy service
    'Circular/Alpha' => 'final class Alpha { public function __construct(private readonly Beta $beta) {} }',
    'Circular/Beta' => 'final class Beta { private ?Alpha $alpha = null; public function setAlpha(Alpha $alpha): void { $this->alpha = $alpha; } }',
    'Circular/Gamma' => 'final class Gamma { public function __construct(private readonly Delta $delta) {} }',
    'Circular/Delta' => 'class Delta { public function __construct(private readonly Gamma $gamma) {} }',

    // Non-shared (new instance on every injection) service and its users
    'NonShared/RequestIdGenerator' => 'final class RequestIdGenerator {}',
    'NonShared/UserA' => 'final class UserA { public function __construct(private readonly RequestIdGenerator $generator) {} }',
    'NonShared/UserB' => 'final class UserB { public function __construct(private readonly RequestIdGenerator $generator) {} }',

    // Parameters and environment variables as arguments
    'Config/AppSettings' => 'final class AppSettings { public function __construct(private readonly string $secret, private readonly int $workers, private readonly string $projectDir, private readonly array $features, private readonly bool $debug) {} }',

    // Private service used exactly once: Symfony inlines it into its consumer
    'Inline/OnlyUsedOnce' => 'final class OnlyUsedOnce {}',
    'Inline/InlineConsumer' => 'final class InlineConsumer { public function __construct(private readonly OnlyUsedOnce $dependency) {} }',

    // Deprecated service
    'Deprecated/LegacyGateway' => 'final class LegacyGateway {}',

    // Registered by resource but excluded (gets the container.excluded tag)
    'Excluded/ExcludedValueObject' => 'final class ExcludedValueObject {}',

    // Very deep namespace with a very long class name
    'Very/Deeply/Nested/Name/Space/That/Goes/On/And/On/For/A/While/ExtremelyLongServiceClassNameThatKeepsGoingToTestTruncationAndWrappingInTheGraphNodesOfTheInspector' => 'final class ExtremelyLongServiceClassNameThatKeepsGoingToTestTruncationAndWrappingInTheGraphNodesOfTheInspector { public function __construct(private readonly \\App\\Factory\\Connection $connection) {} }',
];

$count = 0;
foreach ($classes as $relative => $code) {
    $path = "$src/$relative.php";
    $namespace = 'App\\'.str_replace('/', '\\', dirname($relative));
    if (!is_dir(dirname($path))) {
        mkdir(dirname($path), 0777, true);
    }
    file_put_contents($path, "<?php\n\n// Generated by bin/generate.php - do not edit\n\nnamespace $namespace;\n\n$code\n");
    ++$count;
}

echo "Wrote $count edge-case classes.\n";
