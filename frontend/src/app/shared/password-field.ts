import { Component, booleanAttribute, forwardRef, input, signal } from '@angular/core';
import { ControlValueAccessor, NG_VALUE_ACCESSOR } from '@angular/forms';

let nextId = 0;

/** Campo de senha com botão de mostrar/ocultar. Use com ngModel, como os demais campos. */
@Component({
  selector: 'app-password-field',
  templateUrl: './password-field.html',
  styleUrl: './password-field.scss',
  providers: [
    { provide: NG_VALUE_ACCESSOR, useExisting: forwardRef(() => PasswordField), multi: true },
  ],
})
export class PasswordField implements ControlValueAccessor {
  readonly label = input.required<string>();
  /** Texto do botão de visibilidade, por exemplo "nova senha". Por padrão usa o rótulo do campo. */
  readonly visibilityLabel = input<string | null>(null);
  readonly autocomplete = input('current-password');
  readonly describedBy = input<string | null>(null);
  readonly maxlength = input<string | number | null>(null);
  readonly required = input(false, { transform: booleanAttribute });
  protected readonly id = `password-field-${nextId++}`;
  protected readonly value = signal('');
  protected readonly visible = signal(false);
  protected readonly disabled = signal(false);
  protected onChange: (value: string) => void = () => {};
  protected onTouched: () => void = () => {};

  protected toggleLabel() {
    const target = (this.visibilityLabel() ?? this.label()).toLowerCase();
    return `${this.visible() ? 'Ocultar' : 'Mostrar'} ${target}`;
  }

  protected update(value: string) {
    this.value.set(value);
    this.onChange(value);
  }

  writeValue(value: string | null) {
    this.value.set(value ?? '');
    if (!value) this.visible.set(false);
  }
  registerOnChange(fn: (value: string) => void) {
    this.onChange = fn;
  }
  registerOnTouched(fn: () => void) {
    this.onTouched = fn;
  }
  setDisabledState(disabled: boolean) {
    this.disabled.set(disabled);
    if (disabled) this.visible.set(false);
  }
}
